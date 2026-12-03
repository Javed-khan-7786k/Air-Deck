package com.airdeck.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTests {

    @Test
    fun `round trip serialization of all core input events`() {
        val events = listOf(
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 1L,
                timestampMs = 1700000000000L,
                targetScreenWidth = 1340,
                targetScreenHeight = 800,
                eventType = EventType.POINTER_MOVE,
                payload = EventPayload.PointerMove(dx = 0.025f, dy = -0.015f, x = 0.5f, y = 0.5f)
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 2L,
                eventType = EventType.POINTER_DOWN,
                payload = EventPayload.PointerDown(x = 0.2f, y = 0.8f, button = MouseButton.LEFT)
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 3L,
                eventType = EventType.POINTER_UP,
                payload = EventPayload.PointerUp(x = 0.4f, y = 0.6f, button = MouseButton.LEFT)
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 4L,
                eventType = EventType.LEFT_CLICK,
                payload = EventPayload.LeftClick()
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 5L,
                eventType = EventType.RIGHT_CLICK,
                payload = EventPayload.RightClick()
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 6L,
                eventType = EventType.DOUBLE_CLICK,
                payload = EventPayload.DoubleClick()
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 7L,
                eventType = EventType.LONG_PRESS,
                payload = EventPayload.LongPress()
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 8L,
                eventType = EventType.SCROLL,
                payload = EventPayload.Scroll(deltaX = 0f, deltaY = -120f)
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 9L,
                eventType = EventType.KEY_DOWN,
                payload = EventPayload.KeyDown(RemoteKeyCode.KEY_C, ModifierMask(ctrl = true))
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 10L,
                eventType = EventType.KEY_UP,
                payload = EventPayload.KeyUp(RemoteKeyCode.KEY_C, ModifierMask(ctrl = true))
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 11L,
                eventType = EventType.TEXT_INPUT,
                payload = EventPayload.TextInput("Hello Tab A7!")
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 12L,
                eventType = EventType.BACK,
                payload = EventPayload.NavigationAction(NavigationType.BACK)
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 13L,
                eventType = EventType.HOME,
                payload = EventPayload.NavigationAction(NavigationType.HOME)
            ),
            ProtocolEnvelope(
                sessionId = "sess-1",
                sequence = 14L,
                eventType = EventType.RECENT_APPS,
                payload = EventPayload.NavigationAction(NavigationType.RECENT_APPS)
            )
        )

        events.forEach { envelope ->
            val encoded = ProtocolJson.encode(envelope)
            val decoded = ProtocolJson.decode(encoded).getOrThrow()
            assertEquals(envelope, decoded)
            assertEquals(ValidationResult.Valid, ProtocolValidator.validate(decoded))
        }
    }

    @Test
    fun `validator rejects mismatched event type, invalid coordinates, NaN, and bad version`() {
        val mismatched = ProtocolEnvelope(
            eventType = EventType.LEFT_CLICK,
            payload = EventPayload.RightClick()
        )
        assertTrue(ProtocolValidator.validate(mismatched) is ValidationResult.Invalid)

        val outOfRange = ProtocolEnvelope(
            eventType = EventType.LEFT_CLICK,
            payload = EventPayload.LeftClick(x = 1.2f, y = 0.5f)
        )
        assertTrue(ProtocolValidator.validate(outOfRange) is ValidationResult.Invalid)

        val nanMove = ProtocolEnvelope(
            eventType = EventType.POINTER_MOVE,
            payload = EventPayload.PointerMove(dx = Float.NaN, dy = 0f)
        )
        assertTrue(ProtocolValidator.validate(nanMove) is ValidationResult.Invalid)

        val badVersion = ProtocolEnvelope(
            protocolVersion = 99,
            eventType = EventType.HOME,
            payload = EventPayload.NavigationAction(NavigationType.HOME)
        )
        val versionResult = ProtocolValidator.validate(badVersion) as ValidationResult.Invalid
        assertEquals(ProtocolErrorCode.UNSUPPORTED_VERSION, versionResult.code)

        val tooLongText = ProtocolEnvelope(
            eventType = EventType.TEXT_INPUT,
            payload = EventPayload.TextInput("a".repeat(ProtocolConstants.MAX_TEXT_INPUT_LENGTH + 1))
        )
        assertTrue(ProtocolValidator.validate(tooLongText) is ValidationResult.Invalid)
    }

    @Test
    fun `coordinate mapper handles heterogeneous tablet and phone screen resolutions`() {
        // Samsung Galaxy Tab A7 Lite landscape: 1340 x 800
        val center = NormalizedPoint(0.5f, 0.5f)
        val tabPx = CoordinateMapper.normalizedToTargetPx(center, 1340, 800)
        assertEquals(669.5f, tabPx.x, 0.01f)
        assertEquals(399.5f, tabPx.y, 0.01f)

        // Clamping at boundaries
        val moved = CoordinateMapper.applyNormalizedDelta(NormalizedPoint(0.95f, 0.05f), 0.2f, -0.2f)
        assertEquals(1.0f, moved.x, 0.0001f)
        assertEquals(0.0f, moved.y, 0.0001f)

        // Round-trip pixel -> normalized -> pixel on 2400x1080
        val norm = CoordinateMapper.targetPxToNormalized(1200f, 540f, 2400, 1080)
        val back = CoordinateMapper.normalizedToTargetPx(norm, 2400, 1080)
        assertEquals(1200f, back.x, 0.5f)
        assertEquals(540f, back.y, 0.5f)
    }

    @Test
    fun `touchpad motion calculator produces smooth bounded deltas and respects acceleration`() {
        val slow = TouchpadMotionCalculator.computeNormalizedDelta(
            rawDxPx = 2f,
            rawDyPx = 0f,
            touchpadWidthPx = 600f,
            touchpadHeightPx = 400f,
            sensitivity = 1.0f,
            accelerationEnabled = true
        )
        val fast = TouchpadMotionCalculator.computeNormalizedDelta(
            rawDxPx = 60f,
            rawDyPx = 0f,
            touchpadWidthPx = 600f,
            touchpadHeightPx = 400f,
            sensitivity = 1.0f,
            accelerationEnabled = true
        )
        assertTrue(slow.dx > 0f)
        // Fast flick per-pixel gain should exceed slow motion per-pixel gain
        assertTrue((fast.dx / 60f) > (slow.dx / 2f))

        val nanResult = TouchpadMotionCalculator.computeNormalizedDelta(
            Float.NaN, 10f, 500f, 500f, 1.0f
        )
        assertEquals(0f, nanResult.dx, 0f)
        assertEquals(0f, nanResult.dy, 0f)
    }

    @Test
    fun `pairing security and discovery codec`() {
        val pin = PairingSecurity.generatePin(6)
        assertEquals(6, pin.length)
        assertTrue(pin.all { it.isDigit() })

        val token1 = PairingSecurity.generateToken()
        val token2 = PairingSecurity.generateToken()
        assertEquals(64, token1.length)
        assertNotEquals(token1, token2)

        val nonce = PairingSecurity.generateId()
        val proof1 = PairingSecurity.computePinProof(pin, nonce)
        val proof2 = PairingSecurity.computePinProof(pin, nonce)
        assertTrue(PairingSecurity.constantTimeEquals(proof1, proof2))
        assertFalse(PairingSecurity.constantTimeEquals(proof1, PairingSecurity.computePinProof("000000", nonce)))

        val ann = DiscoveryAnnouncement(
            deviceId = "tab-a7",
            deviceName = "Galaxy Tab A7 Lite",
            wsPort = 47778,
            screenWidthPx = 1340,
            screenHeightPx = 800
        )
        val decoded = DiscoveryCodec.decodeAnnouncement(DiscoveryCodec.encodeAnnouncement(ann)).getOrThrow()
        assertEquals(ann, decoded)
    }
}

