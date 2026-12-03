package com.airdeck.target

import android.view.KeyEvent
import com.airdeck.protocol.CoordinateMapper
import com.airdeck.protocol.NormalizedPoint
import com.airdeck.protocol.RemoteKeyCode
import com.airdeck.target.input.RemoteInputMethodService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TargetUnitTests {

    @Test
    fun `remote keycodes map cleanly to Android KeyEvent constants`() {
        assertEquals(KeyEvent.KEYCODE_ENTER, RemoteInputMethodService.mapToAndroidKeyCode(RemoteKeyCode.ENTER))
        assertEquals(KeyEvent.KEYCODE_DEL, RemoteInputMethodService.mapToAndroidKeyCode(RemoteKeyCode.BACKSPACE))
        assertEquals(KeyEvent.KEYCODE_TAB, RemoteInputMethodService.mapToAndroidKeyCode(RemoteKeyCode.TAB))
        assertEquals(KeyEvent.KEYCODE_ESCAPE, RemoteInputMethodService.mapToAndroidKeyCode(RemoteKeyCode.ESCAPE))
        assertEquals(KeyEvent.KEYCODE_DPAD_UP, RemoteInputMethodService.mapToAndroidKeyCode(RemoteKeyCode.ARROW_UP))
        assertEquals(KeyEvent.KEYCODE_F12, RemoteInputMethodService.mapToAndroidKeyCode(RemoteKeyCode.F12))
        assertEquals(KeyEvent.KEYCODE_A, RemoteInputMethodService.mapToAndroidKeyCode(RemoteKeyCode.KEY_A))
        assertNotNull(RemoteInputMethodService.mapToAndroidKeyCode(RemoteKeyCode.SPACE))
        assertNull(RemoteInputMethodService.mapToAndroidKeyCode(RemoteKeyCode.FN))
    }

    @Test
    fun `normalized pointer maps accurately across landscape tablet and portrait phone sizes`() {
        val bottomRight = NormalizedPoint(1f, 1f)
        val tab = CoordinateMapper.normalizedToTargetPx(bottomRight, 1340, 800)
        assertEquals(1339f, tab.x, 0.01f)
        assertEquals(799f, tab.y, 0.01f)

        val phone = CoordinateMapper.normalizedToTargetPx(NormalizedPoint(0.25f, 0.75f), 1080, 2400)
        assertEquals(269.75f, phone.x, 0.5f)
        assertEquals(1799.25f, phone.y, 0.5f)
    }
}

