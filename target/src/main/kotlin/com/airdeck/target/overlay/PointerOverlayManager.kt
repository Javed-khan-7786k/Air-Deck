package com.airdeck.target.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.airdeck.target.data.PointerAppearance
import com.airdeck.target.data.TargetSettings
import kotlin.math.roundToInt

data class ScreenDimensions(
    val widthPx: Int,
    val heightPx: Int,
    val rotationDegrees: Int
)

class PointerOverlayManager(private val context: Context) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var pointerView: PointerOverlayView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var attached = false

    private var currentSettings = TargetSettings()
    private var lastX = 0f
    private var lastY = 0f
    private var hasConnectedClient = false

    private val autoHideRunnable = Runnable {
        pointerView?.visibility = View.GONE
    }

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun currentScreenDimensions(): ScreenDimensions {
        val rotationDegrees = try {
            @Suppress("DEPRECATION")
            val rotation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.rotation ?: windowManager.defaultDisplay.rotation
            } else {
                windowManager.defaultDisplay.rotation
            }
            when (rotation) {
                android.view.Surface.ROTATION_90 -> 90
                android.view.Surface.ROTATION_180 -> 180
                android.view.Surface.ROTATION_270 -> 270
                else -> 0
            }
        } catch (_: Exception) {
            0
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            if (bounds.width() > 0 && bounds.height() > 0) {
                return ScreenDimensions(bounds.width(), bounds.height(), rotationDegrees)
            }
        }
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        return ScreenDimensions(
            widthPx = metrics.widthPixels.coerceAtLeast(1),
            heightPx = metrics.heightPixels.coerceAtLeast(1),
            rotationDegrees = rotationDegrees
        )
    }

    fun applySettings(settings: TargetSettings) {
        currentSettings = settings
        mainHandler.post {
            pointerView?.updateStyle(
                appearance = settings.pointerAppearance,
                sizeDp = settings.pointerSizeDp,
                colorArgb = settings.pointerColorArgb.toInt()
            )
            updateViewDimensions()
            refreshVisibility()
        }
    }

    fun setClientConnected(connected: Boolean) {
        hasConnectedClient = connected
        mainHandler.post {
            if (connected) {
                ensureAttached()
                val dims = currentScreenDimensions()
                if (lastX == 0f && lastY == 0f) {
                    lastX = dims.widthPx / 2f
                    lastY = dims.heightPx / 2f
                }
                updatePositionInternal(lastX, lastY)
                refreshVisibility()
            } else {
                detach()
            }
        }
    }

    fun movePointer(px: Float, py: Float) {
        lastX = px
        lastY = py
        mainHandler.post {
            if (!canDrawOverlays()) return@post
            if (!attached && hasConnectedClient) {
                ensureAttached()
            }
            updatePositionInternal(px, py)
            refreshVisibility()
            scheduleAutoHideIfNeeded()
        }
    }

    fun triggerClickPulse(isSecondary: Boolean = false) {
        mainHandler.post {
            pointerView?.triggerRipple(isSecondary)
            refreshVisibility()
            scheduleAutoHideIfNeeded()
        }
    }

    fun detach() {
        mainHandler.removeCallbacks(autoHideRunnable)
        mainHandler.post {
            val view = pointerView
            if (attached && view != null) {
                runCatching { windowManager.removeViewImmediate(view) }
            }
            pointerView = null
            layoutParams = null
            attached = false
        }
    }

    private fun ensureAttached() {
        if (attached || !canDrawOverlays()) return
        val view = PointerOverlayView(context).apply {
            updateStyle(
                appearance = currentSettings.pointerAppearance,
                sizeDp = currentSettings.pointerSizeDp,
                colorArgb = currentSettings.pointerColorArgb.toInt()
            )
        }
        val boxPx = view.requiredWindowSizePx()
        val params = WindowManager.LayoutParams(
            boxPx,
            boxPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = lastX.roundToInt() - view.hotspotOffsetPx()
            y = lastY.roundToInt() - view.hotspotOffsetPx()
        }

        val added = runCatching {
            windowManager.addView(view, params)
            true
        }.getOrDefault(false)

        if (added) {
            pointerView = view
            layoutParams = params
            attached = true
        }
    }

    private fun updateViewDimensions() {
        val view = pointerView ?: return
        val params = layoutParams ?: return
        if (!attached) return
        val boxPx = view.requiredWindowSizePx()
        if (params.width != boxPx || params.height != boxPx) {
            params.width = boxPx
            params.height = boxPx
            params.x = lastX.roundToInt() - view.hotspotOffsetPx()
            params.y = lastY.roundToInt() - view.hotspotOffsetPx()
            runCatching { windowManager.updateViewLayout(view, params) }
        }
    }

    private fun updatePositionInternal(px: Float, py: Float) {
        val view = pointerView ?: return
        val params = layoutParams ?: return
        if (!attached) return
        val offset = view.hotspotOffsetPx()
        params.x = px.roundToInt() - offset
        params.y = py.roundToInt() - offset
        runCatching { windowManager.updateViewLayout(view, params) }
    }

    private fun refreshVisibility() {
        val view = pointerView ?: return
        val visible = hasConnectedClient && currentSettings.pointerVisible && canDrawOverlays()
        view.visibility = if (visible) View.VISIBLE else View.GONE
    }

    private fun scheduleAutoHideIfNeeded() {
        mainHandler.removeCallbacks(autoHideRunnable)
        val hideSec = currentSettings.pointerAutoHideSeconds
        if (hideSec > 0 && currentSettings.pointerVisible) {
            mainHandler.postDelayed(autoHideRunnable, hideSec * 1000L)
        }
    }
}

private class PointerOverlayView(context: Context) : View(context) {
    private val density = context.resources.displayMetrics.density
    private var appearance = PointerAppearance.ARROW
    private var sizeDp = 26f
    private var accentColor = 0xFFF59E0B.toInt()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x55000000
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val arrowPath = Path()
    private var rippleProgress = -1f
    private var rippleColor = accentColor

    private val rippleAnimator = object : Runnable {
        override fun run() {
            if (rippleProgress in 0f..1f) {
                rippleProgress += 0.14f
                if (rippleProgress > 1f) {
                    rippleProgress = -1f
                } else {
                    invalidate()
                    postDelayed(this, 16L)
                }
            }
            invalidate()
        }
    }

    fun updateStyle(appearance: PointerAppearance, sizeDp: Float, colorArgb: Int) {
        this.appearance = appearance
        this.sizeDp = sizeDp.coerceIn(16f, 52f)
        this.accentColor = colorArgb
        invalidate()
    }

    fun requiredWindowSizePx(): Int = ((sizeDp * 2.2f) * density).roundToInt().coerceAtLeast(48)

    fun hotspotOffsetPx(): Int {
        return when (appearance) {
            PointerAppearance.ARROW -> (14f * density).roundToInt()
            PointerAppearance.DOT, PointerAppearance.RING -> requiredWindowSizePx() / 2
        }
    }

    fun triggerRipple(isSecondary: Boolean) {
        removeCallbacks(rippleAnimator)
        rippleColor = if (isSecondary) 0xFF38BDF8.toInt() else accentColor
        rippleProgress = 0.05f
        post(rippleAnimator)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val sizePx = sizeDp * density
        val hotspot = hotspotOffsetPx().toFloat()

        if (rippleProgress in 0f..1f) {
            val radius = (sizePx * 0.35f) + (sizePx * 0.75f * rippleProgress)
            val alpha = ((1f - rippleProgress) * 210).roundToInt().coerceIn(0, 255)
            ripplePaint.color = (rippleColor and 0x00FFFFFF) or (alpha shl 24)
            ripplePaint.strokeWidth = 2.5f * density
            canvas.drawCircle(hotspot, hotspot, radius, ripplePaint)
        }

        when (appearance) {
            PointerAppearance.ARROW -> {
                val ox = hotspot
                val oy = hotspot
                arrowPath.reset()
                arrowPath.moveTo(ox, oy)
                arrowPath.lineTo(ox, oy + sizePx * 0.96f)
                arrowPath.lineTo(ox + sizePx * 0.27f, oy + sizePx * 0.72f)
                arrowPath.lineTo(ox + sizePx * 0.45f, oy + sizePx * 1.04f)
                arrowPath.lineTo(ox + sizePx * 0.59f, oy + sizePx * 0.96f)
                arrowPath.lineTo(ox + sizePx * 0.41f, oy + sizePx * 0.65f)
                arrowPath.lineTo(ox + sizePx * 0.72f, oy + sizePx * 0.64f)
                arrowPath.close()

                shadowPaint.strokeWidth = 4.2f * density
                canvas.drawPath(arrowPath, shadowPaint)

                fillPaint.color = accentColor
                canvas.drawPath(arrowPath, fillPaint)

                strokePaint.color = Color.WHITE
                strokePaint.strokeWidth = 1.9f * density
                canvas.drawPath(arrowPath, strokePaint)
            }

            PointerAppearance.DOT -> {
                val r = sizePx * 0.34f
                shadowPaint.strokeWidth = 3f * density
                canvas.drawCircle(hotspot, hotspot, r + 1.5f * density, shadowPaint)
                fillPaint.color = accentColor
                canvas.drawCircle(hotspot, hotspot, r, fillPaint)
                strokePaint.color = Color.WHITE
                strokePaint.strokeWidth = 2f * density
                canvas.drawCircle(hotspot, hotspot, r, strokePaint)
            }

            PointerAppearance.RING -> {
                val outer = sizePx * 0.44f
                val inner = sizePx * 0.12f
                shadowPaint.strokeWidth = 4f * density
                canvas.drawCircle(hotspot, hotspot, outer, shadowPaint)
                strokePaint.color = accentColor
                strokePaint.strokeWidth = 2.6f * density
                canvas.drawCircle(hotspot, hotspot, outer, strokePaint)
                fillPaint.color = Color.WHITE
                canvas.drawCircle(hotspot, hotspot, inner, fillPaint)
            }
        }
    }
}

