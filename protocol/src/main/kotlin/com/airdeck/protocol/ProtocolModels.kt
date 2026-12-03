package com.airdeck.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object ProtocolConstants {
    const val PROTOCOL_VERSION = 1
    const val DEFAULT_WS_PORT = 47778
    const val DISCOVERY_UDP_PORT = 47777
    const val NSD_SERVICE_TYPE = "_airdeck._tcp."
    const val NSD_SERVICE_NAME_PREFIX = "AirDeck-"
    const val HEARTBEAT_INTERVAL_MS = 3_000L
    const val HEARTBEAT_TIMEOUT_MS = 9_000L
    const val MAX_TEXT_INPUT_LENGTH = 512
}

@Serializable
enum class EventType {
    PAIR_REQUEST,
    AUTH_REQUEST,
    AUTH_CHALLENGE,
    AUTH_SUCCESS,
    AUTH_ERROR,
    HEARTBEAT_PING,
    HEARTBEAT_PONG,
    SCREEN_METRICS_UPDATE,
    CAPABILITIES_UPDATE,
    ERROR,
    POINTER_MOVE,
    POINTER_DOWN,
    POINTER_UP,
    LEFT_CLICK,
    RIGHT_CLICK,
    DOUBLE_CLICK,
    SCROLL,
    LONG_PRESS,
    KEY_DOWN,
    KEY_UP,
    TEXT_INPUT,
    BACK,
    HOME,
    RECENT_APPS
}

@Serializable
enum class MouseButton {
    LEFT,
    RIGHT,
    MIDDLE
}

@Serializable
enum class RightClickBehavior {
    LONG_PRESS_CONTEXT,
    BACK_NAVIGATION,
    DISABLED
}

@Serializable
enum class ProtocolErrorCode {
    UNSUPPORTED_VERSION,
    INVALID_MESSAGE,
    UNAUTHORIZED,
    INVALID_PIN,
    INVALID_TOKEN,
    ACCESSIBILITY_DISABLED,
    OVERLAY_DISABLED,
    IME_INACTIVE,
    NO_EDITABLE_FOCUS,
    GESTURE_FAILED,
    RATE_LIMITED,
    INTERNAL_ERROR
}

@Serializable
enum class RemoteKeyCode {
    ESCAPE,
    TAB,
    CAPS_LOCK,
    SHIFT_LEFT,
    CTRL_LEFT,
    ALT_LEFT,
    SUPER,
    FN,
    ENTER,
    BACKSPACE,
    DELETE,
    SPACE,
    ARROW_UP,
    ARROW_DOWN,
    ARROW_LEFT,
    ARROW_RIGHT,
    HOME_KEY,
    END_KEY,
    PAGE_UP,
    PAGE_DOWN,
    F1, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12,
    KEY_A, KEY_B, KEY_C, KEY_D, KEY_E, KEY_F, KEY_G, KEY_H, KEY_I, KEY_J,
    KEY_K, KEY_L, KEY_M, KEY_N, KEY_O, KEY_P, KEY_Q, KEY_R, KEY_S, KEY_T,
    KEY_U, KEY_V, KEY_W, KEY_X, KEY_Y, KEY_Z,
    KEY_0, KEY_1, KEY_2, KEY_3, KEY_4, KEY_5, KEY_6, KEY_7, KEY_8, KEY_9,
    MINUS,
    EQUALS,
    LEFT_BRACKET,
    RIGHT_BRACKET,
    BACKSLASH,
    SEMICOLON,
    APOSTROPHE,
    GRAVE,
    COMMA,
    PERIOD,
    SLASH,
    COPY,
    PASTE,
    CUT,
    SELECT_ALL,
    UNDO
}

@Serializable
data class ModifierMask(
    val shift: Boolean = false,
    val ctrl: Boolean = false,
    val alt: Boolean = false
)

@Serializable
data class TargetCapabilities(
    val accessibilityEnabled: Boolean,
    val overlayEnabled: Boolean,
    val imeEnabled: Boolean,
    val imeActive: Boolean,
    val supportsTrueRightClick: Boolean = false,
    val rightClickBehavior: RightClickBehavior = RightClickBehavior.LONG_PRESS_CONTEXT,
    val backendName: String = "STANDARD_ACCESSIBILITY_IME"
)

@Serializable
data class ProtocolEnvelope(
    val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION,
    val sessionId: String = "",
    val sequence: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
    val targetScreenWidth: Int? = null,
    val targetScreenHeight: Int? = null,
    val eventType: EventType,
    val payload: EventPayload
)

@Serializable
sealed interface EventPayload {
    @Serializable
    @SerialName("PAIR_REQUEST")
    data class PairRequest(
        val controllerId: String,
        val controllerName: String,
        val pin: String,
        val pinProof: String? = null
    ) : EventPayload

    @Serializable
    @SerialName("AUTH_REQUEST")
    data class AuthRequest(
        val controllerId: String,
        val controllerName: String,
        val sessionToken: String
    ) : EventPayload

    @Serializable
    @SerialName("AUTH_CHALLENGE")
    data class AuthChallenge(
        val nonce: String,
        val targetDeviceId: String,
        val targetDeviceName: String,
        val protocolVersion: Int = ProtocolConstants.PROTOCOL_VERSION
    ) : EventPayload

    @Serializable
    @SerialName("AUTH_SUCCESS")
    data class AuthSuccess(
        val sessionId: String,
        val sessionToken: String,
        val targetDeviceId: String,
        val targetDeviceName: String,
        val screenWidthPx: Int,
        val screenHeightPx: Int,
        val pointerNormalizedX: Float,
        val pointerNormalizedY: Float,
        val capabilities: TargetCapabilities
    ) : EventPayload

    @Serializable
    @SerialName("AUTH_ERROR")
    data class AuthError(
        val code: ProtocolErrorCode,
        val message: String
    ) : EventPayload

    @Serializable
    @SerialName("HEARTBEAT_PING")
    data class HeartbeatPing(
        val clientTimeMs: Long
    ) : EventPayload

    @Serializable
    @SerialName("HEARTBEAT_PONG")
    data class HeartbeatPong(
        val clientTimeMs: Long,
        val serverTimeMs: Long
    ) : EventPayload

    @Serializable
    @SerialName("SCREEN_METRICS_UPDATE")
    data class ScreenMetricsUpdate(
        val screenWidthPx: Int,
        val screenHeightPx: Int,
        val rotationDegrees: Int = 0
    ) : EventPayload

    @Serializable
    @SerialName("CAPABILITIES_UPDATE")
    data class CapabilitiesUpdate(
        val capabilities: TargetCapabilities
    ) : EventPayload

    @Serializable
    @SerialName("ERROR")
    data class ErrorResponse(
        val code: ProtocolErrorCode,
        val message: String,
        val recoverable: Boolean = true
    ) : EventPayload

    @Serializable
    @SerialName("POINTER_MOVE")
    data class PointerMove(
        val dx: Float,
        val dy: Float,
        val x: Float? = null,
        val y: Float? = null
    ) : EventPayload

    @Serializable
    @SerialName("POINTER_DOWN")
    data class PointerDown(
        val x: Float? = null,
        val y: Float? = null,
        val button: MouseButton = MouseButton.LEFT
    ) : EventPayload

    @Serializable
    @SerialName("POINTER_UP")
    data class PointerUp(
        val x: Float? = null,
        val y: Float? = null,
        val button: MouseButton = MouseButton.LEFT
    ) : EventPayload

    @Serializable
    @SerialName("LEFT_CLICK")
    data class LeftClick(
        val x: Float? = null,
        val y: Float? = null
    ) : EventPayload

    @Serializable
    @SerialName("RIGHT_CLICK")
    data class RightClick(
        val x: Float? = null,
        val y: Float? = null
    ) : EventPayload

    @Serializable
    @SerialName("DOUBLE_CLICK")
    data class DoubleClick(
        val x: Float? = null,
        val y: Float? = null
    ) : EventPayload

    @Serializable
    @SerialName("LONG_PRESS")
    data class LongPress(
        val x: Float? = null,
        val y: Float? = null
    ) : EventPayload

    @Serializable
    @SerialName("SCROLL")
    data class Scroll(
        val deltaX: Float,
        val deltaY: Float,
        val x: Float? = null,
        val y: Float? = null
    ) : EventPayload

    @Serializable
    @SerialName("KEY_DOWN")
    data class KeyDown(
        val keyCode: RemoteKeyCode,
        val modifiers: ModifierMask = ModifierMask()
    ) : EventPayload

    @Serializable
    @SerialName("KEY_UP")
    data class KeyUp(
        val keyCode: RemoteKeyCode,
        val modifiers: ModifierMask = ModifierMask()
    ) : EventPayload

    @Serializable
    @SerialName("TEXT_INPUT")
    data class TextInput(
        val text: String,
        val modifiers: ModifierMask = ModifierMask()
    ) : EventPayload

    @Serializable
    @SerialName("NAVIGATION")
    data class NavigationAction(
        val action: NavigationType
    ) : EventPayload
}

@Serializable
enum class NavigationType {
    BACK,
    HOME,
    RECENT_APPS
}

object ProtocolJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "kind"
    }

    fun encode(envelope: ProtocolEnvelope): String = json.encodeToString(envelope)

    fun decode(raw: String): Result<ProtocolEnvelope> = runCatching {
        json.decodeFromString<ProtocolEnvelope>(raw)
    }
}

