package com.airdeck.target.input

import android.content.Context
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import com.airdeck.protocol.ModifierMask
import com.airdeck.protocol.RemoteKeyCode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class RemoteInputMethodService : InputMethodService() {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        _instance.value = this
    }

    override fun onDestroy() {
        if (_instance.value === this) {
            _instance.value = null
        }
        _inputActive.value = false
        super.onDestroy()
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        _inputActive.value = currentInputConnection != null
    }

    override fun onFinishInput() {
        super.onFinishInput()
        _inputActive.value = false
    }

    override fun onCreateInputView(): View {
        // Minimal slim status strip when AirDeck Remote Keyboard is active on the target screen
        val density = resources.displayMetrics.density
        val padH = (16 * density).toInt()
        val padV = (8 * density).toInt()
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xFF141820.toInt())
            setPadding(padH, padV, padH, padV)
            addView(
                TextView(context).apply {
                    text = "AirDeck Remote Keyboard active — type from your controller"
                    setTextColor(0xFFE2E8F0.toInt())
                    textSize = 12f
                }
            )
        }
    }

    fun commitRemoteText(text: String): Boolean {
        val ic = currentInputConnection ?: return false
        mainHandler.post {
            currentInputConnection?.commitText(text, 1)
        }
        return true
    }

    fun handleRemoteKey(keyCode: RemoteKeyCode, modifiers: ModifierMask, isDown: Boolean): Boolean {
        val ic = currentInputConnection ?: return false
        mainHandler.post {
            val conn = currentInputConnection ?: return@post
            if (isDown && modifiers.ctrl) {
                when (keyCode) {
                    RemoteKeyCode.KEY_A, RemoteKeyCode.SELECT_ALL -> {
                        conn.performContextMenuAction(android.R.id.selectAll)
                        return@post
                    }
                    RemoteKeyCode.KEY_C, RemoteKeyCode.COPY -> {
                        conn.performContextMenuAction(android.R.id.copy)
                        return@post
                    }
                    RemoteKeyCode.KEY_V, RemoteKeyCode.PASTE -> {
                        conn.performContextMenuAction(android.R.id.paste)
                        return@post
                    }
                    RemoteKeyCode.KEY_X, RemoteKeyCode.CUT -> {
                        conn.performContextMenuAction(android.R.id.cut)
                        return@post
                    }
                    RemoteKeyCode.KEY_Z, RemoteKeyCode.UNDO -> {
                        conn.performContextMenuAction(android.R.id.undo)
                        return@post
                    }
                    else -> Unit
                }
            }

            if (isDown) {
                when (keyCode) {
                    RemoteKeyCode.SELECT_ALL -> {
                        conn.performContextMenuAction(android.R.id.selectAll)
                        return@post
                    }
                    RemoteKeyCode.COPY -> {
                        conn.performContextMenuAction(android.R.id.copy)
                        return@post
                    }
                    RemoteKeyCode.PASTE -> {
                        conn.performContextMenuAction(android.R.id.paste)
                        return@post
                    }
                    RemoteKeyCode.CUT -> {
                        conn.performContextMenuAction(android.R.id.cut)
                        return@post
                    }
                    RemoteKeyCode.UNDO -> {
                        conn.performContextMenuAction(android.R.id.undo)
                        return@post
                    }
                    else -> Unit
                }
            }

            val androidKeyCode = mapToAndroidKeyCode(keyCode) ?: return@post
            val metaState = buildMetaState(modifiers)
            val now = SystemClock.uptimeMillis()
            val action = if (isDown) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
            conn.sendKeyEvent(
                KeyEvent(
                    now,
                    now,
                    action,
                    androidKeyCode,
                    0,
                    metaState,
                    KeyCharacterMap.VIRTUAL_KEYBOARD,
                    0
                )
            )
        }
        return ic != null
    }

    private fun buildMetaState(modifiers: ModifierMask): Int {
        var meta = 0
        if (modifiers.shift) meta = meta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        if (modifiers.ctrl) meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (modifiers.alt) meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        return meta
    }

    companion object {
        private val _instance = MutableStateFlow<RemoteInputMethodService?>(null)
        val instance: StateFlow<RemoteInputMethodService?> = _instance.asStateFlow()

        private val _inputActive = MutableStateFlow(false)
        val inputActive: StateFlow<Boolean> = _inputActive.asStateFlow()

        fun isImeEnabled(context: Context): Boolean {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            val packagePrefix = "${context.packageName}/"
            return imm.enabledInputMethodList.any { it.id.startsWith(packagePrefix) }
        }

        fun isImeSelected(context: Context): Boolean {
            val currentIme = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            ) ?: return false
            return currentIme.startsWith("${context.packageName}/")
        }

        fun mapToAndroidKeyCode(keyCode: RemoteKeyCode): Int? = when (keyCode) {
            RemoteKeyCode.ESCAPE -> KeyEvent.KEYCODE_ESCAPE
            RemoteKeyCode.TAB -> KeyEvent.KEYCODE_TAB
            RemoteKeyCode.CAPS_LOCK -> KeyEvent.KEYCODE_CAPS_LOCK
            RemoteKeyCode.SHIFT_LEFT -> KeyEvent.KEYCODE_SHIFT_LEFT
            RemoteKeyCode.CTRL_LEFT -> KeyEvent.KEYCODE_CTRL_LEFT
            RemoteKeyCode.ALT_LEFT -> KeyEvent.KEYCODE_ALT_LEFT
            RemoteKeyCode.SUPER -> KeyEvent.KEYCODE_META_LEFT
            RemoteKeyCode.ENTER -> KeyEvent.KEYCODE_ENTER
            RemoteKeyCode.BACKSPACE -> KeyEvent.KEYCODE_DEL
            RemoteKeyCode.DELETE -> KeyEvent.KEYCODE_FORWARD_DEL
            RemoteKeyCode.SPACE -> KeyEvent.KEYCODE_SPACE
            RemoteKeyCode.ARROW_UP -> KeyEvent.KEYCODE_DPAD_UP
            RemoteKeyCode.ARROW_DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
            RemoteKeyCode.ARROW_LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
            RemoteKeyCode.ARROW_RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            RemoteKeyCode.HOME_KEY -> KeyEvent.KEYCODE_MOVE_HOME
            RemoteKeyCode.END_KEY -> KeyEvent.KEYCODE_MOVE_END
            RemoteKeyCode.PAGE_UP -> KeyEvent.KEYCODE_PAGE_UP
            RemoteKeyCode.PAGE_DOWN -> KeyEvent.KEYCODE_PAGE_DOWN
            RemoteKeyCode.F1 -> KeyEvent.KEYCODE_F1
            RemoteKeyCode.F2 -> KeyEvent.KEYCODE_F2
            RemoteKeyCode.F3 -> KeyEvent.KEYCODE_F3
            RemoteKeyCode.F4 -> KeyEvent.KEYCODE_F4
            RemoteKeyCode.F5 -> KeyEvent.KEYCODE_F5
            RemoteKeyCode.F6 -> KeyEvent.KEYCODE_F6
            RemoteKeyCode.F7 -> KeyEvent.KEYCODE_F7
            RemoteKeyCode.F8 -> KeyEvent.KEYCODE_F8
            RemoteKeyCode.F9 -> KeyEvent.KEYCODE_F9
            RemoteKeyCode.F10 -> KeyEvent.KEYCODE_F10
            RemoteKeyCode.F11 -> KeyEvent.KEYCODE_F11
            RemoteKeyCode.F12 -> KeyEvent.KEYCODE_F12
            RemoteKeyCode.KEY_A -> KeyEvent.KEYCODE_A
            RemoteKeyCode.KEY_B -> KeyEvent.KEYCODE_B
            RemoteKeyCode.KEY_C -> KeyEvent.KEYCODE_C
            RemoteKeyCode.KEY_D -> KeyEvent.KEYCODE_D
            RemoteKeyCode.KEY_E -> KeyEvent.KEYCODE_E
            RemoteKeyCode.KEY_F -> KeyEvent.KEYCODE_F
            RemoteKeyCode.KEY_G -> KeyEvent.KEYCODE_G
            RemoteKeyCode.KEY_H -> KeyEvent.KEYCODE_H
            RemoteKeyCode.KEY_I -> KeyEvent.KEYCODE_I
            RemoteKeyCode.KEY_J -> KeyEvent.KEYCODE_J
            RemoteKeyCode.KEY_K -> KeyEvent.KEYCODE_K
            RemoteKeyCode.KEY_L -> KeyEvent.KEYCODE_L
            RemoteKeyCode.KEY_M -> KeyEvent.KEYCODE_M
            RemoteKeyCode.KEY_N -> KeyEvent.KEYCODE_N
            RemoteKeyCode.KEY_O -> KeyEvent.KEYCODE_O
            RemoteKeyCode.KEY_P -> KeyEvent.KEYCODE_P
            RemoteKeyCode.KEY_Q -> KeyEvent.KEYCODE_Q
            RemoteKeyCode.KEY_R -> KeyEvent.KEYCODE_R
            RemoteKeyCode.KEY_S -> KeyEvent.KEYCODE_S
            RemoteKeyCode.KEY_T -> KeyEvent.KEYCODE_T
            RemoteKeyCode.KEY_U -> KeyEvent.KEYCODE_U
            RemoteKeyCode.KEY_V -> KeyEvent.KEYCODE_V
            RemoteKeyCode.KEY_W -> KeyEvent.KEYCODE_W
            RemoteKeyCode.KEY_X -> KeyEvent.KEYCODE_X
            RemoteKeyCode.KEY_Y -> KeyEvent.KEYCODE_Y
            RemoteKeyCode.KEY_Z -> KeyEvent.KEYCODE_Z
            RemoteKeyCode.KEY_0 -> KeyEvent.KEYCODE_0
            RemoteKeyCode.KEY_1 -> KeyEvent.KEYCODE_1
            RemoteKeyCode.KEY_2 -> KeyEvent.KEYCODE_2
            RemoteKeyCode.KEY_3 -> KeyEvent.KEYCODE_3
            RemoteKeyCode.KEY_4 -> KeyEvent.KEYCODE_4
            RemoteKeyCode.KEY_5 -> KeyEvent.KEYCODE_5
            RemoteKeyCode.KEY_6 -> KeyEvent.KEYCODE_6
            RemoteKeyCode.KEY_7 -> KeyEvent.KEYCODE_7
            RemoteKeyCode.KEY_8 -> KeyEvent.KEYCODE_8
            RemoteKeyCode.KEY_9 -> KeyEvent.KEYCODE_9
            RemoteKeyCode.MINUS -> KeyEvent.KEYCODE_MINUS
            RemoteKeyCode.EQUALS -> KeyEvent.KEYCODE_EQUALS
            RemoteKeyCode.LEFT_BRACKET -> KeyEvent.KEYCODE_LEFT_BRACKET
            RemoteKeyCode.RIGHT_BRACKET -> KeyEvent.KEYCODE_RIGHT_BRACKET
            RemoteKeyCode.BACKSLASH -> KeyEvent.KEYCODE_BACKSLASH
            RemoteKeyCode.SEMICOLON -> KeyEvent.KEYCODE_SEMICOLON
            RemoteKeyCode.APOSTROPHE -> KeyEvent.KEYCODE_APOSTROPHE
            RemoteKeyCode.GRAVE -> KeyEvent.KEYCODE_GRAVE
            RemoteKeyCode.COMMA -> KeyEvent.KEYCODE_COMMA
            RemoteKeyCode.PERIOD -> KeyEvent.KEYCODE_PERIOD
            RemoteKeyCode.SLASH -> KeyEvent.KEYCODE_SLASH
            RemoteKeyCode.FN -> null
            RemoteKeyCode.COPY -> KeyEvent.KEYCODE_COPY
            RemoteKeyCode.PASTE -> KeyEvent.KEYCODE_PASTE
            RemoteKeyCode.CUT -> KeyEvent.KEYCODE_CUT
            RemoteKeyCode.SELECT_ALL, RemoteKeyCode.UNDO -> null
        }
    }
}

