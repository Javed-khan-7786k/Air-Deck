package com.airdeck.controller.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airdeck.protocol.MouseButton
import com.airdeck.protocol.TouchpadMotionCalculator
import kotlin.math.hypot

@Composable
fun TouchpadArea(
    modifier: Modifier = Modifier,
    sensitivity: Float,
    accelerationEnabled: Boolean,
    naturalScroll: Boolean,
    tapToClick: Boolean,
    showMouseButtons: Boolean,
    hapticsEnabled: Boolean,
    isConnected: Boolean,
    onPointerMove: (dx: Float, dy: Float) -> Unit,
    onPointerDown: (MouseButton) -> Unit,
    onPointerUp: (MouseButton) -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onDoubleClick: () -> Unit,
    onLongPress: () -> Unit,
    onScroll: (deltaX: Float, deltaY: Float) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var padSize by remember { mutableStateOf(IntSize(600, 400)) }
    var activeTouchPos by remember { mutableStateOf<Offset?>(null) }
    var isDragging by remember { mutableStateOf(false) }

    val curSensitivity by rememberUpdatedState(sensitivity)
    val curAccel by rememberUpdatedState(accelerationEnabled)
    val curNaturalScroll by rememberUpdatedState(naturalScroll)
    val curTapToClick by rememberUpdatedState(tapToClick)
    val curHaptics by rememberUpdatedState(hapticsEnabled)

    fun pulse() {
        if (curHaptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(ControllerPalette.chassisSurface())
            .border(1.dp, ControllerPalette.chassisBorder(), RoundedCornerShape(14.dp))
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ControllerPalette.touchpadSurface())
                .border(
                    width = 1.dp,
                    color = if (isDragging) ControllerPalette.accent() else ControllerPalette.keyBorder(),
                    shape = RoundedCornerShape(12.dp)
                )
                .onSizeChanged { padSize = it }
                .pointerInput(Unit) {
                    val touchSlopPx = viewConfiguration.touchSlop
                    val doubleTapWindowMs = 260L
                    val longPressTimeoutMs = 480L
                    var lastSingleTapUpMs = 0L

                    awaitPointerEventScope {
                        while (true) {
                            val firstDownEvent = awaitPointerEvent(PointerEventPass.Main)
                            val firstDown = firstDownEvent.changes.firstOrNull { it.pressed } ?: continue
                            val downTimeMs = System.currentTimeMillis()
                            val startPos = firstDown.position
                            var prevSinglePos = startPos
                            var totalMove = 0f
                            var maxPointers = 1
                            var twoFingerPrevAvg: Offset? = null
                            var twoFingerMoved = false
                            var longPressFired = false

                            // Check if this touch starts right after a tap -> click-and-drag!
                            val isTapAndHoldDragCandidate = (downTimeMs - lastSingleTapUpMs) <= doubleTapWindowMs
                            var dragActive = false

                            activeTouchPos = startPos

                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val pressedChanges = event.changes.filter { it.pressed }

                                if (pressedChanges.isEmpty()) {
                                    // All fingers lifted
                                    val elapsed = System.currentTimeMillis() - downTimeMs
                                    if (dragActive) {
                                        onPointerUp(MouseButton.LEFT)
                                        isDragging = false
                                    } else if (maxPointers == 2 && !twoFingerMoved && elapsed < 360L) {
                                        pulse()
                                        onRightClick()
                                    } else if (maxPointers == 1 && !longPressFired && totalMove <= touchSlopPx) {
                                        if (curTapToClick) {
                                            val now = System.currentTimeMillis()
                                            if (now - lastSingleTapUpMs <= doubleTapWindowMs) {
                                                lastSingleTapUpMs = 0L
                                                pulse()
                                                onDoubleClick()
                                            } else {
                                                lastSingleTapUpMs = now
                                                pulse()
                                                onLeftClick()
                                            }
                                        }
                                    }
                                    activeTouchPos = null
                                    break
                                }

                                maxPointers = maxOf(maxPointers, pressedChanges.size)

                                if (pressedChanges.size >= 2) {
                                    // Two-finger scroll
                                    val p1 = pressedChanges[0].position
                                    val p2 = pressedChanges[1].position
                                    val avg = Offset((p1.x + p2.x) / 2f, (p1.y + p2.y) / 2f)
                                    activeTouchPos = avg
                                    val prev = twoFingerPrevAvg
                                    if (prev != null) {
                                        val dx = avg.x - prev.x
                                        val dy = avg.y - prev.y
                                        if (hypot(dx, dy) > 1.5f) {
                                            twoFingerMoved = true
                                            val sign = if (curNaturalScroll) 1f else -1f
                                            onScroll(dx * 1.4f * sign, dy * 1.4f * sign)
                                        }
                                    }
                                    twoFingerPrevAvg = avg
                                    pressedChanges.forEach { it.consume() }
                                } else {
                                    // Single-finger move / drag / stationary long press
                                    twoFingerPrevAvg = null
                                    val ch = pressedChanges[0]
                                    val pos = ch.position
                                    activeTouchPos = pos

                                    val dx = pos.x - prevSinglePos.x
                                    val dy = pos.y - prevSinglePos.y
                                    val stepDist = hypot(dx, dy)
                                    totalMove += stepDist

                                    if (!dragActive && isTapAndHoldDragCandidate && totalMove > touchSlopPx) {
                                        dragActive = true
                                        isDragging = true
                                        pulse()
                                        onPointerDown(MouseButton.LEFT)
                                    }

                                    val elapsed = System.currentTimeMillis() - downTimeMs
                                    if (!dragActive && !longPressFired && maxPointers == 1 &&
                                        totalMove <= touchSlopPx && elapsed >= longPressTimeoutMs
                                    ) {
                                        longPressFired = true
                                        pulse()
                                        onLongPress()
                                    }

                                    if (stepDist > 0.25f) {
                                        val normDelta = TouchpadMotionCalculator.computeNormalizedDelta(
                                            rawDxPx = dx,
                                            rawDyPx = dy,
                                            touchpadWidthPx = padSize.width.toFloat(),
                                            touchpadHeightPx = padSize.height.toFloat(),
                                            sensitivity = curSensitivity,
                                            accelerationEnabled = curAccel
                                        )
                                        onPointerMove(normDelta.dx, normDelta.dy)
                                        prevSinglePos = pos
                                    }
                                    ch.consume()
                                }
                            }
                        }
                    }
                }
        ) {
            // Minimal subtle center hint when idle, plus live finger contact halo when touching
            val touch = activeTouchPos
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (touch != null) {
                    drawCircle(
                        color = Color(0xFFF59E0B).copy(alpha = 0.22f),
                        radius = 24.dp.toPx(),
                        center = touch
                    )
                    drawCircle(
                        color = Color(0xFFF59E0B),
                        radius = 12.dp.toPx(),
                        center = touch,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }

            if (touch == null) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (isConnected) "1-finger move/tap • 2-finger scroll/right-click • Tap-hold drag"
                        else "Touchpad ready — connect to target device",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    )
                }
            }
        }

        if (showMouseButtons) {
            Spacer(Modifier.height(4.dp))
            val compactButtons = padSize.width < 320
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                MouseHardwareButton(
                    label = if (compactButtons) "L-Click" else "Left Click",
                    modifier = Modifier.weight(1.1f),
                    onDown = {
                        pulse()
                        onPointerDown(MouseButton.LEFT)
                    },
                    onUp = { onPointerUp(MouseButton.LEFT) }
                )
                MouseHardwareButton(
                    label = if (compactButtons) "R-Click" else "Right Click",
                    modifier = Modifier.weight(0.9f),
                    onDown = {
                        pulse()
                        onRightClick()
                    },
                    onUp = {}
                )
            }
        }
    }
}

@Composable
private fun MouseHardwareButton(
    label: String,
    modifier: Modifier = Modifier,
    onDown: () -> Unit,
    onUp: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (pressed) ControllerPalette.accent().copy(alpha = 0.22f)
                else ControllerPalette.keySurface()
            )
            .border(
                1.dp,
                if (pressed) ControllerPalette.accent() else ControllerPalette.keyBorder(),
                RoundedCornerShape(10.dp)
            )
            .pointerInput(label) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onDown()
                        tryAwaitRelease()
                        pressed = false
                        onUp()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (pressed) ControllerPalette.accent() else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

