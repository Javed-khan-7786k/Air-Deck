package com.airdeck.target.input

import android.content.Context
import com.airdeck.protocol.CoordinateMapper
import com.airdeck.protocol.EventPayload
import com.airdeck.protocol.MouseButton
import com.airdeck.protocol.NormalizedPoint
import com.airdeck.protocol.ProtocolErrorCode
import com.airdeck.protocol.RightClickBehavior
import com.airdeck.protocol.TargetCapabilities
import com.airdeck.protocol.TouchpadMotionCalculator
import com.airdeck.target.data.TargetSettings
import com.airdeck.target.overlay.PointerOverlayManager

sealed interface InputDispatchResult {
    data object Ok : InputDispatchResult
    data class Error(val code: ProtocolErrorCode, val message: String, val recoverable: Boolean = true) : InputDispatchResult
}

/**
 * Abstraction layer for executing remote input events on the target Android device.
 *
 * Standard Android implementation uses AccessibilityService + InputMethodService + WindowManager overlay.
 * A future Shizuku/ADB shell-user backend can implement this interface (using InputManager.injectInputEvent)
 * without changing networking, pairing, or protocol handling.
 */
interface TargetInputBackend {
    fun currentCapabilities(): TargetCapabilities
    fun currentNormalizedPointer(): NormalizedPoint
    fun updateSettings(settings: TargetSettings)
    fun dispatch(payload: EventPayload): InputDispatchResult
}

class StandardAndroidInputBackend(
    private val context: Context,
    private val overlayManager: PointerOverlayManager
) : TargetInputBackend {

    @Volatile
    private var settings = TargetSettings()

    @Volatile
    private var pointerNorm = NormalizedPoint(0.5f, 0.5f)

    override fun updateSettings(settings: TargetSettings) {
        this.settings = settings
        overlayManager.applySettings(settings)
    }

    override fun currentNormalizedPointer(): NormalizedPoint = pointerNorm

    override fun currentCapabilities(): TargetCapabilities {
        val a11yEnabled = RemoteInputAccessibilityService.instance.value != null
        val overlayEnabled = overlayManager.canDrawOverlays()
        val imeEnabled = RemoteInputMethodService.isImeEnabled(context)
        val imeActive = RemoteInputMethodService.isImeSelected(context) || RemoteInputMethodService.inputActive.value
        return TargetCapabilities(
            accessibilityEnabled = a11yEnabled,
            overlayEnabled = overlayEnabled,
            imeEnabled = imeEnabled,
            imeActive = imeActive,
            supportsTrueRightClick = false,
            rightClickBehavior = settings.rightClickBehavior,
            backendName = "STANDARD_ACCESSIBILITY_IME"
        )
    }

    override fun dispatch(payload: EventPayload): InputDispatchResult {
        val dims = overlayManager.currentScreenDimensions()
        val a11y = RemoteInputAccessibilityService.instance.value

        return when (payload) {
            is EventPayload.PointerMove -> {
                pointerNorm = if (payload.x != null && payload.y != null) {
                    NormalizedPoint(
                        CoordinateMapper.clampNormalized(payload.x!!),
                        CoordinateMapper.clampNormalized(payload.y!!)
                    )
                } else {
                    val speed = settings.pointerSpeedScale
                    CoordinateMapper.applyNormalizedDelta(
                        pointerNorm,
                        payload.dx * speed,
                        payload.dy * speed
                    )
                }
                val px = CoordinateMapper.normalizedToTargetPx(pointerNorm, dims.widthPx, dims.heightPx)
                overlayManager.movePointer(px.x, px.y)
                a11y?.moveDrag(px.x, px.y)
                InputDispatchResult.Ok
            }

            is EventPayload.PointerDown -> {
                updatePointerIfProvided(payload.x, payload.y)
                if (a11y == null) return accessibilityMissingError()
                val px = CoordinateMapper.normalizedToTargetPx(pointerNorm, dims.widthPx, dims.heightPx)
                overlayManager.movePointer(px.x, px.y)
                if (payload.button == MouseButton.RIGHT) {
                    handleRightClick(a11y, px.x, px.y)
                } else {
                    a11y.beginDrag(px.x, px.y)
                    overlayManager.triggerClickPulse()
                    InputDispatchResult.Ok
                }
            }

            is EventPayload.PointerUp -> {
                updatePointerIfProvided(payload.x, payload.y)
                if (a11y == null) return accessibilityMissingError()
                val px = CoordinateMapper.normalizedToTargetPx(pointerNorm, dims.widthPx, dims.heightPx)
                a11y.endDrag(px.x, px.y)
                InputDispatchResult.Ok
            }

            is EventPayload.LeftClick -> {
                updatePointerIfProvided(payload.x, payload.y)
                if (a11y == null) return accessibilityMissingError()
                val px = CoordinateMapper.normalizedToTargetPx(pointerNorm, dims.widthPx, dims.heightPx)
                overlayManager.movePointer(px.x, px.y)
                overlayManager.triggerClickPulse(isSecondary = false)
                if (a11y.executeClick(px.x, px.y)) InputDispatchResult.Ok
                else gestureFailedError("Tap gesture rejected by system")
            }

            is EventPayload.DoubleClick -> {
                updatePointerIfProvided(payload.x, payload.y)
                if (a11y == null) return accessibilityMissingError()
                val px = CoordinateMapper.normalizedToTargetPx(pointerNorm, dims.widthPx, dims.heightPx)
                overlayManager.movePointer(px.x, px.y)
                overlayManager.triggerClickPulse(isSecondary = false)
                if (a11y.executeDoubleClick(px.x, px.y)) InputDispatchResult.Ok
                else gestureFailedError("Double-tap gesture rejected by system")
            }

            is EventPayload.LongPress -> {
                updatePointerIfProvided(payload.x, payload.y)
                if (a11y == null) return accessibilityMissingError()
                val px = CoordinateMapper.normalizedToTargetPx(pointerNorm, dims.widthPx, dims.heightPx)
                overlayManager.movePointer(px.x, px.y)
                overlayManager.triggerClickPulse(isSecondary = true)
                if (a11y.executeLongPress(px.x, px.y)) InputDispatchResult.Ok
                else gestureFailedError("Long-press gesture rejected by system")
            }

            is EventPayload.RightClick -> {
                updatePointerIfProvided(payload.x, payload.y)
                if (a11y == null) return accessibilityMissingError()
                val px = CoordinateMapper.normalizedToTargetPx(pointerNorm, dims.widthPx, dims.heightPx)
                handleRightClick(a11y, px.x, px.y)
            }

            is EventPayload.Scroll -> {
                updatePointerIfProvided(payload.x, payload.y)
                if (a11y == null) return accessibilityMissingError()
                val px = CoordinateMapper.normalizedToTargetPx(pointerNorm, dims.widthPx, dims.heightPx)
                val scrollDx = TouchpadMotionCalculator.computeScrollPixels(
                    payload.deltaX,
                    dims.widthPx,
                    settings.naturalScroll
                )
                val scrollDy = TouchpadMotionCalculator.computeScrollPixels(
                    payload.deltaY,
                    dims.heightPx,
                    settings.naturalScroll
                )
                if (a11y.executeScroll(px.x, px.y, scrollDx, scrollDy)) InputDispatchResult.Ok
                else gestureFailedError("Scroll gesture rejected by system")
            }

            is EventPayload.TextInput -> {
                val ime = RemoteInputMethodService.instance.value
                if (ime != null && ime.commitRemoteText(payload.text)) {
                    return InputDispatchResult.Ok
                }
                if (a11y != null) {
                    return when (a11y.fallbackTypeText(payload.text)) {
                        FallbackTextResult.SUCCESS -> InputDispatchResult.Ok
                        FallbackTextResult.NO_EDITABLE_FOCUS -> InputDispatchResult.Error(
                            ProtocolErrorCode.NO_EDITABLE_FOCUS,
                            "Tap a text field on the target device or activate AirDeck Remote Keyboard"
                        )
                        FallbackTextResult.UNSUPPORTED_FIELD -> InputDispatchResult.Error(
                            ProtocolErrorCode.IME_INACTIVE,
                            "Field requires AirDeck Remote Keyboard IME to be active"
                        )
                    }
                }
                InputDispatchResult.Error(
                    ProtocolErrorCode.IME_INACTIVE,
                    "Enable AirDeck Remote Keyboard IME or Accessibility Service on target"
                )
            }

            is EventPayload.KeyDown -> {
                val ime = RemoteInputMethodService.instance.value
                if (ime != null && ime.handleRemoteKey(payload.keyCode, payload.modifiers, isDown = true)) {
                    return InputDispatchResult.Ok
                }
                if (a11y != null) {
                    return when (a11y.fallbackKeyAction(payload.keyCode, payload.modifiers)) {
                        FallbackTextResult.SUCCESS -> InputDispatchResult.Ok
                        FallbackTextResult.NO_EDITABLE_FOCUS -> InputDispatchResult.Error(
                            ProtocolErrorCode.IME_INACTIVE,
                            "Switch to AirDeck Remote Keyboard IME for full key input"
                        )
                        FallbackTextResult.UNSUPPORTED_FIELD -> InputDispatchResult.Error(
                            ProtocolErrorCode.IME_INACTIVE,
                            "Key '${payload.keyCode.name}' requires AirDeck Remote Keyboard IME"
                        )
                    }
                }
                InputDispatchResult.Error(
                    ProtocolErrorCode.IME_INACTIVE,
                    "Enable AirDeck Remote Keyboard IME on target device"
                )
            }

            is EventPayload.KeyUp -> {
                val ime = RemoteInputMethodService.instance.value
                ime?.handleRemoteKey(payload.keyCode, payload.modifiers, isDown = false)
                InputDispatchResult.Ok
            }

            is EventPayload.NavigationAction -> {
                if (a11y == null) return accessibilityMissingError()
                if (a11y.performNavigation(payload.action)) InputDispatchResult.Ok
                else gestureFailedError("System navigation action failed")
            }

            else -> InputDispatchResult.Ok
        }
    }

    private fun handleRightClick(
        a11y: RemoteInputAccessibilityService,
        px: Float,
        py: Float
    ): InputDispatchResult {
        return when (settings.rightClickBehavior) {
            RightClickBehavior.LONG_PRESS_CONTEXT -> {
                overlayManager.triggerClickPulse(isSecondary = true)
                if (a11y.executeLongPress(px, py)) InputDispatchResult.Ok
                else gestureFailedError("Context long-press failed")
            }
            RightClickBehavior.BACK_NAVIGATION -> {
                overlayManager.triggerClickPulse(isSecondary = true)
                if (a11y.performNavigation(com.airdeck.protocol.NavigationType.BACK)) InputDispatchResult.Ok
                else gestureFailedError("Back navigation failed")
            }
            RightClickBehavior.DISABLED -> InputDispatchResult.Ok
        }
    }

    private fun updatePointerIfProvided(x: Float?, y: Float?) {
        if (x != null && y != null) {
            pointerNorm = NormalizedPoint(
                CoordinateMapper.clampNormalized(x),
                CoordinateMapper.clampNormalized(y)
            )
        }
    }

    private fun accessibilityMissingError() = InputDispatchResult.Error(
        ProtocolErrorCode.ACCESSIBILITY_DISABLED,
        "Enable AirDeck Remote Input Accessibility Service on the target device"
    )

    private fun gestureFailedError(msg: String) = InputDispatchResult.Error(
        ProtocolErrorCode.GESTURE_FAILED,
        msg
    )
}

