package com.airdeck.controller.network

import com.airdeck.protocol.EventPayload
import com.airdeck.protocol.EventType
import com.airdeck.protocol.ModifierMask
import com.airdeck.protocol.MouseButton
import com.airdeck.protocol.NavigationType
import com.airdeck.protocol.PairingSecurity
import com.airdeck.protocol.ProtocolConstants
import com.airdeck.protocol.ProtocolEnvelope
import com.airdeck.protocol.ProtocolErrorCode
import com.airdeck.protocol.ProtocolJson
import com.airdeck.protocol.RemoteKeyCode
import com.airdeck.protocol.TargetCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val host: String, val port: Int) : ConnectionState
    data class AwaitingPin(
        val host: String,
        val port: Int,
        val targetName: String,
        val errorMessage: String? = null
    ) : ConnectionState

    data class Connected(
        val host: String,
        val port: Int,
        val targetDeviceId: String,
        val targetDeviceName: String,
        val sessionId: String,
        val screenWidthPx: Int,
        val screenHeightPx: Int,
        val capabilities: TargetCapabilities,
        val rttMs: Long? = null
    ) : ConnectionState

    data class Reconnecting(val host: String, val port: Int, val attempt: Int, val reason: String) : ConnectionState
    data class Failed(val message: String) : ConnectionState
}

data class AuthenticatedTargetEvent(
    val host: String,
    val port: Int,
    val targetDeviceId: String,
    val targetDeviceName: String,
    val sessionToken: String
)

class ControllerWebSocketClient(
    private val scope: CoroutineScope,
    private val controllerIdProvider: () -> String,
    private val controllerNameProvider: () -> String,
    private val onAuthenticated: (AuthenticatedTargetEvent) -> Unit
) {
    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .build()

    private val sequence = AtomicLong(1L)

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _remoteAlerts = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val remoteAlerts: SharedFlow<String> = _remoteAlerts.asSharedFlow()

    private var socket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var coalescerJob: Job? = null

    private var currentHost: String = ""
    private var currentPort: Int = ProtocolConstants.DEFAULT_WS_PORT
    private var currentToken: String? = null
    private var currentPin: String? = null
    private var currentNonce: String? = null
    private var currentSessionId: String = ""
    private var lastPongMs: Long = 0L
    private var userDisconnected = true
    private var reconnectAttempt = 0

    // Pointer delta coalescing buffer for smooth 60Hz transmission without flooding
    private val moveLock = Any()
    private var pendingDx = 0f
    private var pendingDy = 0f

    fun connect(host: String, port: Int, savedToken: String? = null, pin: String? = null) {
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        coalescerJob?.cancel()
        socket?.close(1000, "Switching connection")

        currentHost = host.trim()
        currentPort = port
        currentToken = savedToken
        currentPin = pin
        currentNonce = null
        currentSessionId = ""
        userDisconnected = false
        reconnectAttempt = 0

        openSocket()
    }

    fun submitPin(pin: String) {
        currentPin = pin.trim()
        val ws = socket
        val nonce = currentNonce
        if (ws != null && nonce != null) {
            sendPairRequest(ws, currentPin.orEmpty(), nonce)
        } else if (currentHost.isNotBlank()) {
            openSocket()
        }
    }

    fun disconnect() {
        userDisconnected = true
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        coalescerJob?.cancel()
        socket?.close(1000, "Disconnected by controller")
        socket = null
        currentSessionId = ""
        _connectionState.value = ConnectionState.Disconnected
    }

    fun queuePointerMove(dx: Float, dy: Float) {
        if (dx == 0f && dy == 0f) return
        synchronized(moveLock) {
            pendingDx += dx
            pendingDy += dy
        }
    }

    fun sendPointerDown(button: MouseButton = MouseButton.LEFT) =
        sendEvent(EventType.POINTER_DOWN, EventPayload.PointerDown(button = button))

    fun sendPointerUp(button: MouseButton = MouseButton.LEFT) =
        sendEvent(EventType.POINTER_UP, EventPayload.PointerUp(button = button))

    fun sendLeftClick() = sendEvent(EventType.LEFT_CLICK, EventPayload.LeftClick())

    fun sendRightClick() = sendEvent(EventType.RIGHT_CLICK, EventPayload.RightClick())

    fun sendDoubleClick() = sendEvent(EventType.DOUBLE_CLICK, EventPayload.DoubleClick())

    fun sendLongPress() = sendEvent(EventType.LONG_PRESS, EventPayload.LongPress())

    fun sendScroll(deltaX: Float, deltaY: Float) =
        sendEvent(EventType.SCROLL, EventPayload.Scroll(deltaX = deltaX, deltaY = deltaY))

    fun sendTextInput(text: String, modifiers: ModifierMask = ModifierMask()) {
        if (text.isEmpty()) return
        sendEvent(EventType.TEXT_INPUT, EventPayload.TextInput(text = text, modifiers = modifiers))
    }

    fun sendKeyPress(keyCode: RemoteKeyCode, modifiers: ModifierMask = ModifierMask()) {
        sendEvent(EventType.KEY_DOWN, EventPayload.KeyDown(keyCode, modifiers))
        sendEvent(EventType.KEY_UP, EventPayload.KeyUp(keyCode, modifiers))
    }

    fun sendNavigation(action: NavigationType) {
        val type = when (action) {
            NavigationType.BACK -> EventType.BACK
            NavigationType.HOME -> EventType.HOME
            NavigationType.RECENT_APPS -> EventType.RECENT_APPS
        }
        sendEvent(type, EventPayload.NavigationAction(action))
    }

    private fun openSocket() {
        val host = currentHost
        val port = currentPort
        if (host.isBlank()) {
            _connectionState.value = ConnectionState.Failed("Enter a valid target IP address")
            return
        }

        _connectionState.value = if (reconnectAttempt == 0) {
            ConnectionState.Connecting(host, port)
        } else {
            ConnectionState.Reconnecting(host, port, reconnectAttempt, "Restoring connection…")
        }

        val request = Request.Builder().url("ws://$host:$port").build()
        socket = okHttp.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                lastPongMs = System.currentTimeMillis()
                reconnectAttempt = 0
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleIncoming(webSocket, text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                handleDisconnect(reason.ifBlank { "Connection closed" })
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                handleDisconnect(t.message ?: "Network error")
            }
        })
    }

    private fun handleIncoming(ws: WebSocket, raw: String) {
        val envelope = ProtocolJson.decode(raw).getOrNull() ?: return
        when (val p = envelope.payload) {
            is EventPayload.AuthChallenge -> {
                currentNonce = p.nonce
                val token = currentToken
                val pin = currentPin
                when {
                    !token.isNullOrBlank() -> {
                        sendEnvelope(
                            ws,
                            "",
                            EventType.AUTH_REQUEST,
                            EventPayload.AuthRequest(
                                controllerId = controllerIdProvider(),
                                controllerName = controllerNameProvider(),
                                sessionToken = token
                            )
                        )
                    }
                    !pin.isNullOrBlank() -> sendPairRequest(ws, pin, p.nonce)
                    else -> {
                        _connectionState.value = ConnectionState.AwaitingPin(
                            host = currentHost,
                            port = currentPort,
                            targetName = p.targetDeviceName
                        )
                    }
                }
            }

            is EventPayload.AuthSuccess -> {
                currentSessionId = p.sessionId
                currentToken = p.sessionToken
                currentPin = null
                lastPongMs = System.currentTimeMillis()
                _connectionState.value = ConnectionState.Connected(
                    host = currentHost,
                    port = currentPort,
                    targetDeviceId = p.targetDeviceId,
                    targetDeviceName = p.targetDeviceName,
                    sessionId = p.sessionId,
                    screenWidthPx = p.screenWidthPx,
                    screenHeightPx = p.screenHeightPx,
                    capabilities = p.capabilities
                )
                onAuthenticated(
                    AuthenticatedTargetEvent(
                        host = currentHost,
                        port = currentPort,
                        targetDeviceId = p.targetDeviceId,
                        targetDeviceName = p.targetDeviceName,
                        sessionToken = p.sessionToken
                    )
                )
                startHeartbeatLoop(ws)
                startMoveCoalescer()
            }

            is EventPayload.AuthError -> {
                if (p.code == ProtocolErrorCode.INVALID_TOKEN) {
                    currentToken = null
                }
                _connectionState.value = ConnectionState.AwaitingPin(
                    host = currentHost,
                    port = currentPort,
                    targetName = currentHost,
                    errorMessage = p.message
                )
            }

            is EventPayload.HeartbeatPong -> {
                val now = System.currentTimeMillis()
                lastPongMs = now
                val rtt = (now - p.clientTimeMs).coerceAtLeast(0L)
                val curr = _connectionState.value
                if (curr is ConnectionState.Connected) {
                    _connectionState.value = curr.copy(rttMs = rtt)
                }
            }

            is EventPayload.ScreenMetricsUpdate -> {
                val curr = _connectionState.value
                if (curr is ConnectionState.Connected) {
                    _connectionState.value = curr.copy(
                        screenWidthPx = p.screenWidthPx,
                        screenHeightPx = p.screenHeightPx
                    )
                }
            }

            is EventPayload.CapabilitiesUpdate -> {
                val curr = _connectionState.value
                if (curr is ConnectionState.Connected) {
                    _connectionState.value = curr.copy(capabilities = p.capabilities)
                }
            }

            is EventPayload.ErrorResponse -> {
                _remoteAlerts.tryEmit(p.message)
            }

            else -> Unit
        }
    }

    private fun sendPairRequest(ws: WebSocket, pin: String, nonce: String) {
        val proof = PairingSecurity.computePinProof(pin, nonce)
        sendEnvelope(
            ws,
            "",
            EventType.PAIR_REQUEST,
            EventPayload.PairRequest(
                controllerId = controllerIdProvider(),
                controllerName = controllerNameProvider(),
                pin = pin,
                pinProof = proof
            )
        )
    }

    private fun handleDisconnect(reason: String) {
        heartbeatJob?.cancel()
        coalescerJob?.cancel()
        socket = null
        currentSessionId = ""

        if (userDisconnected) {
            _connectionState.value = ConnectionState.Disconnected
            return
        }
        if (_connectionState.value is ConnectionState.AwaitingPin) {
            return
        }

        reconnectAttempt += 1
        if (reconnectAttempt > 8) {
            _connectionState.value = ConnectionState.Failed("Lost connection: $reason")
            return
        }

        val backoffMs = (1000L shl (reconnectAttempt - 1).coerceAtMost(3)).coerceAtMost(8000L)
        _connectionState.value = ConnectionState.Reconnecting(
            host = currentHost,
            port = currentPort,
            attempt = reconnectAttempt,
            reason = reason
        )
        reconnectJob?.cancel()
        reconnectJob = scope.launch(Dispatchers.IO) {
            delay(backoffMs)
            if (isActive && !userDisconnected) {
                openSocket()
            }
        }
    }

    private fun startHeartbeatLoop(ws: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isActive && socket === ws) {
                val now = System.currentTimeMillis()
                if (now - lastPongMs > ProtocolConstants.HEARTBEAT_TIMEOUT_MS) {
                    ws.close(1001, "Heartbeat timeout")
                    break
                }
                sendEnvelope(ws, currentSessionId, EventType.HEARTBEAT_PING, EventPayload.HeartbeatPing(now))
                delay(ProtocolConstants.HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    private fun startMoveCoalescer() {
        coalescerJob?.cancel()
        coalescerJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(16L)
                val (dx, dy) = synchronized(moveLock) {
                    val x = pendingDx
                    val y = pendingDy
                    pendingDx = 0f
                    pendingDy = 0f
                    x to y
                }
                if (dx != 0f || dy != 0f) {
                    sendEvent(EventType.POINTER_MOVE, EventPayload.PointerMove(dx = dx, dy = dy))
                }
            }
        }
    }

    private fun sendEvent(type: EventType, payload: EventPayload) {
        val ws = socket ?: return
        if (currentSessionId.isBlank()) return
        sendEnvelope(ws, currentSessionId, type, payload)
    }

    private fun sendEnvelope(ws: WebSocket, sessionId: String, type: EventType, payload: EventPayload) {
        val connected = _connectionState.value as? ConnectionState.Connected
        val envelope = ProtocolEnvelope(
            protocolVersion = ProtocolConstants.PROTOCOL_VERSION,
            sessionId = sessionId,
            sequence = sequence.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            targetScreenWidth = connected?.screenWidthPx,
            targetScreenHeight = connected?.screenHeightPx,
            eventType = type,
            payload = payload
        )
        ws.send(ProtocolJson.encode(envelope))
    }
}

