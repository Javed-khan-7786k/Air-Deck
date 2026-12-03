package com.airdeck.protocol

import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

data class NormalizedPoint(
    val x: Float,
    val y: Float
)

data class PixelPoint(
    val x: Float,
    val y: Float
)

data class NormalizedDelta(
    val dx: Float,
    val dy: Float
)

object CoordinateMapper {
    fun clampNormalized(value: Float): Float =
        if (!value.isFinite()) 0.5f else value.coerceIn(0f, 1f)

    fun applyNormalizedDelta(
        current: NormalizedPoint,
        dx: Float,
        dy: Float
    ): NormalizedPoint {
        val safeDx = if (dx.isFinite()) dx else 0f
        val safeDy = if (dy.isFinite()) dy else 0f
        return NormalizedPoint(
            x = clampNormalized(current.x + safeDx),
            y = clampNormalized(current.y + safeDy)
        )
    }

    fun normalizedToTargetPx(
        point: NormalizedPoint,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): PixelPoint {
        val w = screenWidthPx.coerceAtLeast(1)
        val h = screenHeightPx.coerceAtLeast(1)
        val px = (clampNormalized(point.x) * (w - 1).toFloat()).coerceIn(0f, (w - 1).toFloat())
        val py = (clampNormalized(point.y) * (h - 1).toFloat()).coerceIn(0f, (h - 1).toFloat())
        return PixelPoint(px, py)
    }

    fun targetPxToNormalized(
        px: Float,
        py: Float,
        screenWidthPx: Int,
        screenHeightPx: Int
    ): NormalizedPoint {
        val w = (screenWidthPx - 1).coerceAtLeast(1).toFloat()
        val h = (screenHeightPx - 1).coerceAtLeast(1).toFloat()
        return NormalizedPoint(
            x = clampNormalized(px / w),
            y = clampNormalized(py / h)
        )
    }
}

object TouchpadMotionCalculator {
    /**
     * Converts controller touchpad pixel deltas into normalized target-screen deltas
     * with smooth non-linear pointer acceleration.
     */
    fun computeNormalizedDelta(
        rawDxPx: Float,
        rawDyPx: Float,
        touchpadWidthPx: Float,
        touchpadHeightPx: Float,
        sensitivity: Float,
        accelerationEnabled: Boolean = true
    ): NormalizedDelta {
        if (!rawDxPx.isFinite() || !rawDyPx.isFinite()) return NormalizedDelta(0f, 0f)
        val safeW = touchpadWidthPx.coerceAtLeast(1f)
        val safeH = touchpadHeightPx.coerceAtLeast(1f)
        val safeSensitivity = sensitivity.coerceIn(0.2f, 4.0f)

        val distance = hypot(rawDxPx, rawDyPx)
        val gain = if (accelerationEnabled && distance > 0f) {
            // Subtle ergonomic acceleration: slow fingers remain pixel-precise, fast flicks cross screen smoothly.
            val normalizedSpeed = (distance / 28f).coerceIn(0.15f, 3.0f)
            (0.75f + 0.45f * normalizedSpeed.pow(0.65f)) * safeSensitivity
        } else {
            safeSensitivity
        }

        val dx = (rawDxPx / safeW) * gain
        val dy = (rawDyPx / safeH) * gain
        return NormalizedDelta(
            dx = dx.coerceIn(-1f, 1f),
            dy = dy.coerceIn(-1f, 1f)
        )
    }

    fun computeScrollPixels(
        scrollDelta: Float,
        screenDimensionPx: Int,
        naturalScroll: Boolean = true
    ): Int {
        if (!scrollDelta.isFinite()) return 0
        val direction = if (naturalScroll) 1f else -1f
        val maxSwipe = (screenDimensionPx * 0.45f).coerceAtLeast(80f)
        return (scrollDelta * direction).coerceIn(-maxSwipe, maxSwipe).roundToInt()
    }
}

