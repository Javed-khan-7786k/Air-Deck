package com.airdeck.target.input

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.airdeck.protocol.ModifierMask
import com.airdeck.protocol.NavigationType
import com.airdeck.protocol.RemoteKeyCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.hypot

class RemoteInputAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var dragStroke: GestureDescription.StrokeDescription? = null
    private var dragLastX = 0f
    private var dragLastY = 0f
    private var dragInFlight = false
    private var pendingDragTarget: Pair<Float, Float>? = null
    private var pendingDragRelease: Pair<Float, Float>? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        _instance.value = this
    }

    override fun onDestroy() {
        if (_instance.value === this) {
            _instance.value = null
        }
        resetDragState()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Focus and window events keep rootInActiveWindow up to date automatically.
    }

    override fun onInterrupt() {
        resetDragState()
    }

    fun executeClick(px: Float, py: Float): Boolean {
        val path = Path().apply { moveTo(px, py) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        return dispatchSingleStroke(stroke)
    }

    fun executeDoubleClick(px: Float, py: Float): Boolean {
        val p1 = Path().apply { moveTo(px, py) }
        val p2 = Path().apply { moveTo(px, py) }
        val s1 = GestureDescription.StrokeDescription(p1, 0L, 40L)
        val s2 = GestureDescription.StrokeDescription(p2, 95L, 40L)
        val gesture = GestureDescription.Builder()
            .addStroke(s1)
            .addStroke(s2)
            .build()
        return dispatchGestureOnMain(gesture)
    }

    fun executeLongPress(px: Float, py: Float): Boolean {
        val path = Path().apply { moveTo(px, py) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 620L)
        return dispatchSingleStroke(stroke)
    }

    fun executeScroll(px: Float, py: Float, deltaXPx: Int, deltaYPx: Int): Boolean {
        if (deltaXPx == 0 && deltaYPx == 0) return true
        val startX = px.coerceAtLeast(1f)
        val startY = py.coerceAtLeast(1f)
        val endX = (startX + deltaXPx).coerceAtLeast(1f)
        val endY = (startY + deltaYPx).coerceAtLeast(1f)
        val distance = hypot((endX - startX).toDouble(), (endY - startY).toDouble())
        if (distance < 4.0) return true
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val duration = distance.toLong().coerceIn(80L, 260L)
        val stroke = GestureDescription.StrokeDescription(path, 0L, duration)
        return dispatchSingleStroke(stroke)
    }

    fun beginDrag(px: Float, py: Float) {
        mainHandler.post {
            resetDragState()
            dragLastX = px
            dragLastY = py
            val path = Path().apply { moveTo(px, py) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 35L, true)
            dragStroke = stroke
            dragInFlight = true
            dispatchDragStep(stroke)
        }
    }

    fun moveDrag(px: Float, py: Float) {
        mainHandler.post {
            if (dragStroke == null) return@post
            pendingDragTarget = px to py
            if (!dragInFlight) {
                flushPendingDrag()
            }
        }
    }

    fun endDrag(px: Float, py: Float) {
        mainHandler.post {
            if (dragStroke == null) return@post
            pendingDragRelease = px to py
            if (!dragInFlight) {
                flushPendingDrag()
            }
        }
    }

    fun performNavigation(action: NavigationType): Boolean {
        val globalAction = when (action) {
            NavigationType.BACK -> GLOBAL_ACTION_BACK
            NavigationType.HOME -> GLOBAL_ACTION_HOME
            NavigationType.RECENT_APPS -> GLOBAL_ACTION_RECENTS
        }
        return performGlobalAction(globalAction)
    }

    fun fallbackTypeText(text: String): FallbackTextResult {
        val node = findEditableFocusNode() ?: return FallbackTextResult.NO_EDITABLE_FOCUS
        return try {
            val current = readActualNodeText(node)
            val selStart = node.textSelectionStart.takeIf { it in 0..current.length } ?: current.length
            val selEnd = node.textSelectionEnd.takeIf { it in selStart..current.length } ?: selStart
            val updated = buildString {
                append(current, 0, selStart)
                append(text)
                append(current, selEnd, current.length)
            }
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated)
            }
            val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (ok) {
                val newCursor = selStart + text.length
                val selArgs = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, newCursor)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, newCursor)
                }
                node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
                FallbackTextResult.SUCCESS
            } else {
                FallbackTextResult.UNSUPPORTED_FIELD
            }
        } finally {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    fun fallbackKeyAction(keyCode: RemoteKeyCode, modifiers: ModifierMask): FallbackTextResult {
        val node = findEditableFocusNode() ?: return FallbackTextResult.NO_EDITABLE_FOCUS
        return try {
            val ok = when {
                modifiers.ctrl && (keyCode == RemoteKeyCode.KEY_A) || keyCode == RemoteKeyCode.SELECT_ALL -> {
                    val len = readActualNodeText(node).length
                    val args = Bundle().apply {
                        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
                    }
                    node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, args)
                }
                modifiers.ctrl && (keyCode == RemoteKeyCode.KEY_C) || keyCode == RemoteKeyCode.COPY ->
                    node.performAction(AccessibilityNodeInfo.ACTION_COPY)
                modifiers.ctrl && (keyCode == RemoteKeyCode.KEY_V) || keyCode == RemoteKeyCode.PASTE ->
                    node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                modifiers.ctrl && (keyCode == RemoteKeyCode.KEY_X) || keyCode == RemoteKeyCode.CUT ->
                    node.performAction(AccessibilityNodeInfo.ACTION_CUT)
                keyCode == RemoteKeyCode.BACKSPACE -> {
                    val current = readActualNodeText(node)
                    val selStart = node.textSelectionStart.takeIf { it in 0..current.length } ?: current.length
                    val selEnd = node.textSelectionEnd.takeIf { it in selStart..current.length } ?: selStart
                    val updated = when {
                        selEnd > selStart -> current.removeRange(selStart, selEnd)
                        selStart > 0 -> current.removeRange(selStart - 1, selStart)
                        else -> current
                    }
                    val args = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, updated)
                    }
                    val changed = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    if (changed) {
                        val cursor = if (selEnd > selStart) selStart else (selStart - 1).coerceAtLeast(0)
                        val selArgs = Bundle().apply {
                            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor)
                            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor)
                        }
                        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
                    }
                    changed
                }
                keyCode == RemoteKeyCode.SPACE -> return fallbackTypeText(" ")
                else -> false
            }
            if (ok) FallbackTextResult.SUCCESS else FallbackTextResult.UNSUPPORTED_FIELD
        } finally {
            @Suppress("DEPRECATION")
            node.recycle()
        }
    }

    private fun findEditableFocusNode(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) {
            return focused
        }
        @Suppress("DEPRECATION")
        focused?.recycle()
        return null
    }

    private fun readActualNodeText(node: AccessibilityNodeInfo): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && node.isShowingHintText) {
            return ""
        }
        return node.text?.toString().orEmpty()
    }

    private fun dispatchSingleStroke(stroke: GestureDescription.StrokeDescription): Boolean {
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGestureOnMain(gesture)
    }

    private fun dispatchGestureOnMain(gesture: GestureDescription): Boolean {
        var dispatched = true
        mainHandler.post {
            dispatched = dispatchGesture(gesture, null, null)
        }
        return dispatched
    }

    private fun dispatchDragStep(stroke: GestureDescription.StrokeDescription) {
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val ok = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    dragInFlight = false
                    flushPendingDrag()
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    resetDragState()
                }
            },
            mainHandler
        )
        if (!ok) {
            resetDragState()
        }
    }

    private fun flushPendingDrag() {
        val currentStroke = dragStroke ?: return
        val release = pendingDragRelease
        if (release != null) {
            pendingDragRelease = null
            pendingDragTarget = null
            val path = Path().apply {
                moveTo(dragLastX, dragLastY)
                lineTo(release.first, release.second)
            }
            val finalStroke = currentStroke.continueStroke(path, 0L, 25L, false)
            dragStroke = null
            dragInFlight = false
            dispatchSingleStroke(finalStroke)
            return
        }

        val target = pendingDragTarget ?: return
        pendingDragTarget = null
        val path = Path().apply {
            moveTo(dragLastX, dragLastY)
            lineTo(target.first, target.second)
        }
        dragLastX = target.first
        dragLastY = target.second
        val nextStroke = currentStroke.continueStroke(path, 0L, 20L, true)
        dragStroke = nextStroke
        dragInFlight = true
        dispatchDragStep(nextStroke)
    }

    private fun resetDragState() {
        dragStroke = null
        dragInFlight = false
        pendingDragTarget = null
        pendingDragRelease = null
    }

    companion object {
        private val _instance = MutableStateFlow<RemoteInputAccessibilityService?>(null)
        val instance: StateFlow<RemoteInputAccessibilityService?> = _instance.asStateFlow()
    }
}

enum class FallbackTextResult {
    SUCCESS,
    NO_EDITABLE_FOCUS,
    UNSUPPORTED_FIELD
}

