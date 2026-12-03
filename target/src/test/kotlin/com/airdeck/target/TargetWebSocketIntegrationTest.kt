package com.airdeck.target

import com.airdeck.protocol.CoordinateMapper
import com.airdeck.protocol.EventPayload
import com.airdeck.protocol.EventType
import com.airdeck.protocol.NavigationType
import com.airdeck.protocol.NormalizedPoint
import com.airdeck.protocol.PairingSecurity
import com.airdeck.protocol.ProtocolEnvelope
import com.airdeck.protocol.ProtocolErrorCode
import com.airdeck.protocol.ProtocolJson
import com.airdeck.protocol.TargetCapabilities
import com.airdeck.target.data.PairedControllerRecord
import com.airdeck.target.data.TargetSettings
import com.airdeck.target.input.InputDispatchResult
import com.airdeck.target.input.TargetInputBackend
import com.airdeck.target.network.OverlaySessionSink
import com.airdeck.target.network.PairedControllerStore
import com.airdeck.target.network.TargetWebSocketServer
import com.airdeck.target.overlay.ScreenDimensions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ServerHandshake
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.URI
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class TargetWebSocketIntegrationTest {

    private class RecordingInputBackend : TargetInputBackend {
        var pointer = NormalizedPoint(0.5f, 0.5f)
        val dispatched = mutableListOf<EventPayload>()

        override fun currentCapabilities() = TargetCapabilities(
            accessibilityEnabled = true,
            overlayEnabled = true,
            imeEnabled = true,
            imeActive = true
        )

        override fun currentNormalizedPointer() = pointer
        override fun updateSettings(settings: TargetSettings) = Unit

        override fun dispatch(payload: EventPayload): InputDispatchResult {
            dispatched.add(payload)
            if (payload is EventPayload.PointerMove) {
                pointer = CoordinateMapper.applyNormalizedDelta(pointer, payload.dx, payload.dy)
            }
            return InputDispatchResult.Ok
        }
    }

    @Test
    fun `full websocket pairing, auth rejection, heartbeat, input dispatch, and token reconnect`() {
        val port = ServerSocket(0).use { it.localPort }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val pairedRecords = mutableListOf<PairedControllerRecord>()
        var settings = TargetSettings(
            deviceId = "tab-a7-test",
            deviceName = "Galaxy Tab A7 Lite",
            pairingPin = "482910",
            wsPort = port
        )
        val store = object : PairedControllerStore {
            override suspend fun savePairedController(record: PairedControllerRecord) {
                pairedRecords.add(record)
                settings = settings.copy(pairedControllers = pairedRecords.toList())
            }
        }
        val overlaySink = object : OverlaySessionSink {
            var connected = false
            override fun currentScreenDimensions() = ScreenDimensions(1340, 800, 90)
            override fun setClientConnected(connected: Boolean) {
                this.connected = connected
            }
        }
        val backend = RecordingInputBackend()
        val server = TargetWebSocketServer(
            port = port,
            scope = scope,
            controllerStore = store,
            inputBackend = backend,
            overlaySink = overlaySink,
            settingsProvider = { settings }
        )

        try {
            server.start()
            Thread.sleep(250L)

            // Client 1: connect, verify challenge, test unauth + wrong PIN + valid PIN + events
            val inbox1 = LinkedBlockingQueue<ProtocolEnvelope>()
            val client1 = object : WebSocketClient(URI("ws://127.0.0.1:$port")) {
                override fun onOpen(handshakedata: ServerHandshake?) = Unit
                override fun onMessage(message: String) {
                    ProtocolJson.decode(message).getOrNull()?.let { inbox1.put(it) }
                }
                override fun onClose(code: Int, reason: String?, remote: Boolean) = Unit
                override fun onError(ex: Exception?) = Unit
            }
            assertTrue(client1.connectBlocking(3, TimeUnit.SECONDS))

            val challenge = inbox1.poll(3, TimeUnit.SECONDS)!!.payload as EventPayload.AuthChallenge
            assertEquals("Galaxy Tab A7 Lite", challenge.targetDeviceName)

            // Unauthenticated input must be rejected
            client1.send(
                ProtocolJson.encode(
                    ProtocolEnvelope(
                        eventType = EventType.LEFT_CLICK,
                        payload = EventPayload.LeftClick()
                    )
                )
            )
            val unauth = inbox1.poll(3, TimeUnit.SECONDS)!!.payload as EventPayload.AuthError
            assertEquals(ProtocolErrorCode.UNAUTHORIZED, unauth.code)

            // Wrong PIN must be rejected
            client1.send(
                ProtocolJson.encode(
                    ProtocolEnvelope(
                        eventType = EventType.PAIR_REQUEST,
                        payload = EventPayload.PairRequest("ctrl-1", "Realme 12 Pro", "000000")
                    )
                )
            )
            val badPin = inbox1.poll(3, TimeUnit.SECONDS)!!.payload as EventPayload.AuthError
            assertEquals(ProtocolErrorCode.INVALID_PIN, badPin.code)

            // Valid PIN with SHA-256 proof succeeds
            val proof = PairingSecurity.computePinProof("482910", challenge.nonce)
            client1.send(
                ProtocolJson.encode(
                    ProtocolEnvelope(
                        eventType = EventType.PAIR_REQUEST,
                        payload = EventPayload.PairRequest("ctrl-1", "Realme 12 Pro", "482910", proof)
                    )
                )
            )
            val authOk = inbox1.poll(3, TimeUnit.SECONDS)!!.payload as EventPayload.AuthSuccess
            assertEquals(1340, authOk.screenWidthPx)
            assertEquals(800, authOk.screenHeightPx)
            assertTrue(overlaySink.connected)

            // Heartbeat Ping -> Pong
            client1.send(
                ProtocolJson.encode(
                    ProtocolEnvelope(
                        sessionId = authOk.sessionId,
                        eventType = EventType.HEARTBEAT_PING,
                        payload = EventPayload.HeartbeatPing(123456L)
                    )
                )
            )
            val pong = inbox1.poll(3, TimeUnit.SECONDS)!!.payload as EventPayload.HeartbeatPong
            assertEquals(123456L, pong.clientTimeMs)

            // Dispatch real input events
            client1.send(
                ProtocolJson.encode(
                    ProtocolEnvelope(
                        sessionId = authOk.sessionId,
                        eventType = EventType.POINTER_MOVE,
                        payload = EventPayload.PointerMove(dx = 0.1f, dy = -0.1f)
                    )
                )
            )
            client1.send(
                ProtocolJson.encode(
                    ProtocolEnvelope(
                        sessionId = authOk.sessionId,
                        eventType = EventType.TEXT_INPUT,
                        payload = EventPayload.TextInput("hello")
                    )
                )
            )
            client1.send(
                ProtocolJson.encode(
                    ProtocolEnvelope(
                        sessionId = authOk.sessionId,
                        eventType = EventType.HOME,
                        payload = EventPayload.NavigationAction(NavigationType.HOME)
                    )
                )
            )
            Thread.sleep(200L)
            assertEquals(3, backend.dispatched.size)
            assertEquals(0.6f, backend.pointer.x, 0.001f)
            assertEquals(0.4f, backend.pointer.y, 0.001f)
            client1.closeBlocking()

            // Client 2: reconnect using saved sessionToken without re-entering PIN
            val inbox2 = LinkedBlockingQueue<ProtocolEnvelope>()
            val client2 = object : WebSocketClient(URI("ws://127.0.0.1:$port")) {
                override fun onOpen(handshakedata: ServerHandshake?) = Unit
                override fun onMessage(message: String) {
                    ProtocolJson.decode(message).getOrNull()?.let { inbox2.put(it) }
                }
                override fun onClose(code: Int, reason: String?, remote: Boolean) = Unit
                override fun onError(ex: Exception?) = Unit
            }
            assertTrue(client2.connectBlocking(3, TimeUnit.SECONDS))
            inbox2.poll(3, TimeUnit.SECONDS) // consume AuthChallenge
            client2.send(
                ProtocolJson.encode(
                    ProtocolEnvelope(
                        eventType = EventType.AUTH_REQUEST,
                        payload = EventPayload.AuthRequest("ctrl-1", "Realme 12 Pro", authOk.sessionToken)
                    )
                )
            )
            val reAuthOk = inbox2.poll(3, TimeUnit.SECONDS)!!.payload as EventPayload.AuthSuccess
            assertEquals("Galaxy Tab A7 Lite", reAuthOk.targetDeviceName)
            client2.closeBlocking()
        } finally {
            server.shutdown()
            scope.cancel()
        }
    }
}

