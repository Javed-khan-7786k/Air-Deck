package com.airdeck.target.network

import com.airdeck.protocol.EventPayload
import com.airdeck.protocol.EventType
import com.airdeck.protocol.PairingSecurity
import com.airdeck.protocol.ProtocolConstants
import com.airdeck.protocol.ProtocolEnvelope
import com.airdeck.protocol.ProtocolErrorCode
import com.airdeck.protocol.ProtocolJson
import com.airdeck.protocol.ProtocolValidator
import com.airdeck.protocol.ValidationResult
import com.airdeck.target.data.PairedControllerRecord
import com.airdeck.target.data.TargetSettings
import com.airdeck.target.input.InputDispatchResult
import com.airdeck.target.input.TargetInputBackend
import com.airdeck.target.overlay.ScreenDimensions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

interface PairedControllerStore {
    suspend fun savePairedController(record: PairedControllerRecord)
}

interface OverlaySessionSink {
    fun currentScreenDimensions(): ScreenDimensions
    fun setClientConnected(connected: Boolean)
}

data class ActiveSessionInfo(
    val sessionId: String,
    val controllerId: String,
    val controllerName: String,
    val remoteAddress: String,
    val connectedAtMs: Long
)

class TargetWebSocketServer(
    port: Int,
    private val scope: CoroutineScope,
    private val controllerStore: PairedControllerStore,
    private val inputBackend: TargetInputBackend,
    private val overlaySink: OverlaySessionSink,
    private val settingsProvider: () -> TargetSettings
) : WebSocketServer(InetSocketAddress("0.0.0.0", port)) {

    private data class ConnectionState(
        val nonce: String = PairingSecurity.generateId(),
        var authenticatedSessionId: String? = null,
        var controllerId: String? = null,
        var controllerName: String? = null,
        var lastActivityMs: Long = System.currentTimeMillis()
    )

    private val connections = ConcurrentHashMap<WebSocket, ConnectionState>()
    private val outgoingSeq = AtomicLong(1L)
    private var watchdogJob: Job? = null

    private val _activeSession = MutableStateFlow<ActiveSessionInfo?>(null)
    val activeSession: StateFlow<ActiveSessionInfo?> = _activeSession.asStateFlow()

    private val _serverRunning = MutableStateFlow(false)
    val serverRunning: StateFlow<Boolean> = _serverRunning.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    init {
        isReuseAddr = true
        connectionLostTimeout = 10
    }

    override fun onStart() {
        _serverRunning.value = true
        _lastError.value = null
        startHeartbeatWatchdog()
    }

    override fun onOpen(conn: WebSocket, handshake: ClientHandshake) {
        val state = ConnectionState()
        connections[conn] = state
        val settings = settingsProvider()
        sendEnvelope(
            conn = conn,
            sessionId = "",
            eventType = EventType.AUTH_CHALLENGE,
            payload = EventPayload.AuthChallenge(
                nonce = state.nonce,
                targetDeviceId = settings.deviceId,
                targetDeviceName = settings.deviceName,
                protocolVersion = ProtocolConstants.PROTOCOL_VERSION
            )
        )
    }

    override fun onMessage(conn: WebSocket, message: String) {
        val state = connections[conn] ?: return
        state.lastActivityMs = System.currentTimeMillis()

        val envelope = ProtocolJson.decode(message).getOrElse {
            sendError(conn, state.authenticatedSessionId.orEmpty(), ProtocolErrorCode.INVALID_MESSAGE, "Malformed JSON")
            return
        }

        when (val validation = ProtocolValidator.validate(envelope)) {
            is ValidationResult.Invalid -> {
                sendError(conn, state.authenticatedSessionId.orEmpty(), validation.code, validation.reason)
                return
            }
            ValidationResult.Valid -> Unit
        }

        when (val payload = envelope.payload) {
            is EventPayload.PairRequest -> handlePairRequest(conn, state, payload)
            is EventPayload.AuthRequest -> handleAuthRequest(conn, state, payload)
            is EventPayload.HeartbeatPing -> {
                sendEnvelope(
                    conn = conn,
                    sessionId = state.authenticatedSessionId.orEmpty(),
                    eventType = EventType.HEARTBEAT_PONG,
                    payload = EventPayload.HeartbeatPong(
                        clientTimeMs = payload.clientTimeMs,
                        serverTimeMs = System.currentTimeMillis()
                    )
                )
            }
            else -> {
                val sessionId = state.authenticatedSessionId
                if (sessionId == null || (envelope.sessionId.isNotBlank() && envelope.sessionId != sessionId)) {
                    sendAuthError(conn, ProtocolErrorCode.UNAUTHORIZED, "Session not authenticated")
                    return
                }
                when (val result = inputBackend.dispatch(payload)) {
                    InputDispatchResult.Ok -> Unit
                    is InputDispatchResult.Error -> {
                        sendError(conn, sessionId, result.code, result.message, result.recoverable)
                    }
                }
            }
        }
    }

    override fun onClose(conn: WebSocket, code: Int, reason: String, remote: Boolean) {
        val removed = connections.remove(conn)
        if (removed?.authenticatedSessionId != null &&
            _activeSession.value?.sessionId == removed.authenticatedSessionId
        ) {
            _activeSession.value = null
            overlaySink.setClientConnected(false)
        }
    }

    override fun onError(conn: WebSocket?, ex: Exception) {
        _lastError.value = ex.message ?: "WebSocket server error"
    }

    fun broadcastCapabilitiesAndMetrics() {
        val caps = inputBackend.currentCapabilities()
        val dims = overlaySink.currentScreenDimensions()
        connections.forEach { (conn, state) ->
            val sessionId = state.authenticatedSessionId ?: return@forEach
            if (conn.isOpen) {
                sendEnvelope(
                    conn,
                    sessionId,
                    EventType.CAPABILITIES_UPDATE,
                    EventPayload.CapabilitiesUpdate(caps)
                )
                sendEnvelope(
                    conn,
                    sessionId,
                    EventType.SCREEN_METRICS_UPDATE,
                    EventPayload.ScreenMetricsUpdate(
                        screenWidthPx = dims.widthPx,
                        screenHeightPx = dims.heightPx,
                        rotationDegrees = dims.rotationDegrees
                    )
                )
            }
        }
    }

    fun disconnectActiveController() {
        connections.keys.forEach { conn ->
            runCatching { conn.close(1000, "Disconnected by target user") }
        }
        connections.clear()
        _activeSession.value = null
        overlaySink.setClientConnected(false)
    }

    fun shutdown() {
        watchdogJob?.cancel()
        watchdogJob = null
        disconnectActiveController()
        _serverRunning.value = false
        runCatching { stop(1000) }
    }

    private fun handlePairRequest(
        conn: WebSocket,
        state: ConnectionState,
        req: EventPayload.PairRequest
    ) {
        val settings = settingsProvider()
        val expectedProof = PairingSecurity.computePinProof(settings.pairingPin, state.nonce)
        val pinMatches = PairingSecurity.constantTimeEquals(req.pin, settings.pairingPin)
        val proofMatches = req.pinProof != null && PairingSecurity.constantTimeEquals(req.pinProof!!, expectedProof)

        if (!pinMatches && !proofMatches) {
            sendAuthError(conn, ProtocolErrorCode.INVALID_PIN, "Incorrect pairing PIN")
            return
        }

        val token = PairingSecurity.generateToken()
        val sessionId = PairingSecurity.generateId()
        val record = PairedControllerRecord(
            controllerId = req.controllerId,
            controllerName = req.controllerName,
            sessionToken = token,
            pairedAtMs = System.currentTimeMillis()
        )
        scope.launch {
            controllerStore.savePairedController(record)
        }
        promoteAuthenticatedSession(conn, state, sessionId, token, req.controllerId, req.controllerName)
    }

    private fun handleAuthRequest(
        conn: WebSocket,
        state: ConnectionState,
        req: EventPayload.AuthRequest
    ) {
        val settings = settingsProvider()
        val match = settings.pairedControllers.firstOrNull {
            it.controllerId == req.controllerId &&
                PairingSecurity.constantTimeEquals(it.sessionToken, req.sessionToken)
        }
        if (match == null) {
            sendAuthError(conn, ProtocolErrorCode.INVALID_TOKEN, "Session token invalid or revoked — pair with PIN")
            return
        }
        val sessionId = PairingSecurity.generateId()
        promoteAuthenticatedSession(conn, state, sessionId, match.sessionToken, req.controllerId, req.controllerName)
    }

    private fun promoteAuthenticatedSession(
        conn: WebSocket,
        state: ConnectionState,
        sessionId: String,
        token: String,
        controllerId: String,
        controllerName: String
    ) {
        // Single active controller at a time: close any previous authenticated session cleanly.
        connections.forEach { (otherConn, otherState) ->
            if (otherConn !== conn && otherState.authenticatedSessionId != null) {
                runCatching { otherConn.close(1000, "Replaced by new controller session") }
                connections.remove(otherConn)
            }
        }

        state.authenticatedSessionId = sessionId
        state.controllerId = controllerId
        state.controllerName = controllerName

        val settings = settingsProvider()
        val dims = overlaySink.currentScreenDimensions()
        val pointer = inputBackend.currentNormalizedPointer()
        val remoteIp = conn.remoteSocketAddress?.address?.hostAddress ?: "local"

        _activeSession.value = ActiveSessionInfo(
            sessionId = sessionId,
            controllerId = controllerId,
            controllerName = controllerName,
            remoteAddress = remoteIp,
            connectedAtMs = System.currentTimeMillis()
        )
        overlaySink.setClientConnected(true)

        sendEnvelope(
            conn = conn,
            sessionId = sessionId,
            eventType = EventType.AUTH_SUCCESS,
            payload = EventPayload.AuthSuccess(
                sessionId = sessionId,
                sessionToken = token,
                targetDeviceId = settings.deviceId,
                targetDeviceName = settings.deviceName,
                screenWidthPx = dims.widthPx,
                screenHeightPx = dims.heightPx,
                pointerNormalizedX = pointer.x,
                pointerNormalizedY = pointer.y,
                capabilities = inputBackend.currentCapabilities()
            )
        )
    }

    private fun startHeartbeatWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(ProtocolConstants.HEARTBEAT_INTERVAL_MS)
                val now = System.currentTimeMillis()
                connections.forEach { (conn, state) ->
                    if (now - state.lastActivityMs > ProtocolConstants.HEARTBEAT_TIMEOUT_MS * 2) {
                        runCatching { conn.close(1001, "Heartbeat timeout") }
                    }
                }
            }
        }
    }

    private fun sendAuthError(conn: WebSocket, code: ProtocolErrorCode, msg: String) {
        sendEnvelope(conn, "", EventType.AUTH_ERROR, EventPayload.AuthError(code, msg))
    }

    private fun sendError(
        conn: WebSocket,
        sessionId: String,
        code: ProtocolErrorCode,
        msg: String,
        recoverable: Boolean = true
    ) {
        sendEnvelope(conn, sessionId, EventType.ERROR, EventPayload.ErrorResponse(code, msg, recoverable))
    }

    private fun sendEnvelope(
        conn: WebSocket,
        sessionId: String,
        eventType: EventType,
        payload: EventPayload
    ) {
        if (!conn.isOpen) return
        val dims = overlaySink.currentScreenDimensions()
        val envelope = ProtocolEnvelope(
            protocolVersion = ProtocolConstants.PROTOCOL_VERSION,
            sessionId = sessionId,
            sequence = outgoingSeq.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            targetScreenWidth = dims.widthPx,
            targetScreenHeight = dims.heightPx,
            eventType = eventType,
            payload = payload
        )
        runCatching { conn.send(ProtocolJson.encode(envelope)) }
    }
}

