package com.airdeck.controller

import com.airdeck.controller.data.ControllerSettings
import com.airdeck.controller.ui.ControllerUiState
import com.airdeck.controller.ui.KeyboardModifierState
import com.airdeck.controller.ui.LayoutMode
import com.airdeck.protocol.TouchpadMotionCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerUnitTests {

    @Test
    fun `layout mode shifts cleanly between split, keyboard only, and touchpad only`() {
        val split = ControllerUiState(
            settings = ControllerSettings(keyboardEnabled = true, mouseEnabled = true)
        )
        assertEquals(LayoutMode.SPLIT, split.layoutMode)

        val keyboardOnly = ControllerUiState(
            settings = ControllerSettings(keyboardEnabled = true, mouseEnabled = false)
        )
        assertEquals(LayoutMode.KEYBOARD_ONLY, keyboardOnly.layoutMode)

        val touchpadOnly = ControllerUiState(
            settings = ControllerSettings(keyboardEnabled = false, mouseEnabled = true)
        )
        assertEquals(LayoutMode.TOUCHPAD_ONLY, touchpadOnly.layoutMode)

        assertTrue(split.settings.codingBarEnabled)
        assertEquals(0.72f, split.settings.splitRatio, 0.001f)
    }

    @Test
    fun `keyboard modifier state xor shift and caps lock properly`() {
        val neither = KeyboardModifierState(shift = false, capsLock = false)
        assertFalse(neither.effectiveShift)

        val capsOnly = KeyboardModifierState(shift = false, capsLock = true)
        assertTrue(capsOnly.effectiveShift)

        val both = KeyboardModifierState(shift = true, capsLock = true)
        assertFalse(both.effectiveShift)

        val mask = KeyboardModifierState(shift = true, ctrl = true, alt = false).toMask()
        assertTrue(mask.shift)
        assertTrue(mask.ctrl)
        assertFalse(mask.alt)
    }

    @Test
    fun `natural scroll toggle flips scroll pixel direction`() {
        val natural = TouchpadMotionCalculator.computeScrollPixels(
            scrollDelta = 120f,
            screenDimensionPx = 800,
            naturalScroll = true
        )
        val traditional = TouchpadMotionCalculator.computeScrollPixels(
            scrollDelta = 120f,
            screenDimensionPx = 800,
            naturalScroll = false
        )
        assertEquals(120, natural)
        assertEquals(-120, traditional)
    }
}

