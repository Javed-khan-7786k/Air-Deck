package com.airdeck.controller.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airdeck.protocol.ModifierMask
import com.airdeck.protocol.NavigationType
import com.airdeck.protocol.RemoteKeyCode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class KeyboardModifierState(
    val shift: Boolean = false,
    val capsLock: Boolean = false,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val fn: Boolean = false,
    val symbolsLayer: Boolean = false
) {
    val effectiveShift: Boolean get() = shift xor capsLock
    fun toMask(): ModifierMask = ModifierMask(
        shift = effectiveShift,
        ctrl = ctrl,
        alt = alt
    )
}

private sealed interface KeyAction {
    data class CharKey(
        val lower: String,
        val upper: String,
        val keyCode: RemoteKeyCode,
        val fnKeyCode: RemoteKeyCode? = null,
        val fnLabel: String? = null
    ) : KeyAction

    data class SpecialKey(
        val keyCode: RemoteKeyCode,
        val fnKeyCode: RemoteKeyCode? = null
    ) : KeyAction

    data class NavKey(val nav: NavigationType) : KeyAction
    data object ToggleShift : KeyAction
    data object ToggleCaps : KeyAction
    data object ToggleCtrl : KeyAction
    data object ToggleAlt : KeyAction
    data object ToggleFn : KeyAction
    data object ToggleSymbols : KeyAction
}

private data class KeySpec(
    val label: String,
    val subLabel: String? = null,
    val weight: Float = 1f,
    val action: KeyAction,
    val isAccent: Boolean = false,
    val repeatable: Boolean = false
)

@Composable
fun KeyboardArea(
    modifier: Modifier = Modifier,
    hapticsEnabled: Boolean,
    onTextInput: (String, ModifierMask) -> Unit,
    onKeyPress: (RemoteKeyCode, ModifierMask) -> Unit,
    onNavigation: (NavigationType) -> Unit
) {
    var modState by remember { mutableStateOf(KeyboardModifierState()) }
    val haptic = LocalHapticFeedback.current

    fun dispatchKey(spec: KeySpec) {
        if (hapticsEnabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        when (val a = spec.action) {
            KeyAction.ToggleShift -> modState = modState.copy(shift = !modState.shift)
            KeyAction.ToggleCaps -> modState = modState.copy(capsLock = !modState.capsLock)
            KeyAction.ToggleCtrl -> modState = modState.copy(ctrl = !modState.ctrl)
            KeyAction.ToggleAlt -> modState = modState.copy(alt = !modState.alt)
            KeyAction.ToggleFn -> modState = modState.copy(fn = !modState.fn)
            KeyAction.ToggleSymbols -> modState = modState.copy(symbolsLayer = !modState.symbolsLayer)
            is KeyAction.NavKey -> onNavigation(a.nav)
            is KeyAction.SpecialKey -> {
                val code = if (modState.fn && a.fnKeyCode != null) a.fnKeyCode else a.keyCode
                onKeyPress(code, modState.toMask())
                if (modState.shift || modState.ctrl || modState.alt) {
                    modState = modState.copy(shift = false, ctrl = false, alt = false)
                }
            }
            is KeyAction.CharKey -> {
                if (modState.fn && a.fnKeyCode != null) {
                    onKeyPress(a.fnKeyCode, modState.toMask())
                } else if (modState.ctrl || modState.alt) {
                    onKeyPress(a.keyCode, modState.toMask())
                } else {
                    val ch = if (modState.effectiveShift) a.upper else a.lower
                    onTextInput(ch, ModifierMask(shift = modState.effectiveShift))
                }
                if (modState.shift || modState.ctrl || modState.alt) {
                    modState = modState.copy(shift = false, ctrl = false, alt = false)
                }
            }
        }
    }

    val rows = remember(modState) { buildKeyboardRows(modState) }

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ControllerPalette.chassisSurface())
            .border(1.dp, ControllerPalette.chassisBorder(), RoundedCornerShape(16.dp))
            .padding(6.dp)
    ) {
        val compactHeight = maxHeight < 210.dp
        val rowSpacing = if (compactHeight) 4.dp else 6.dp
        val keySpacing = if (maxWidth < 420.dp) 3.dp else 5.dp

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(rowSpacing)
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(keySpacing)
                ) {
                    row.forEach { key ->
                        val activeToggle = when (key.action) {
                            KeyAction.ToggleShift -> modState.shift
                            KeyAction.ToggleCaps -> modState.capsLock
                            KeyAction.ToggleCtrl -> modState.ctrl
                            KeyAction.ToggleAlt -> modState.alt
                            KeyAction.ToggleFn -> modState.fn
                            KeyAction.ToggleSymbols -> modState.symbolsLayer
                            else -> false
                        }
                        KeyCap(
                            spec = key,
                            isToggledOn = activeToggle,
                            compact = compactHeight,
                            onActivate = { dispatchKey(key) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.KeyCap(
    spec: KeySpec,
    isToggledOn: Boolean,
    compact: Boolean,
    onActivate: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val bgColor = when {
        pressed -> ControllerPalette.accent().copy(alpha = 0.28f)
        isToggledOn -> ControllerPalette.accent().copy(alpha = 0.20f)
        spec.isAccent -> ControllerPalette.modifierKeySurface()
        else -> ControllerPalette.keySurface()
    }
    val borderColor = when {
        pressed || isToggledOn -> ControllerPalette.accent()
        else -> ControllerPalette.keyBorder()
    }
    val labelColor = when {
        isToggledOn || pressed -> ControllerPalette.accent()
        spec.isAccent -> ControllerPalette.accentSoft()
        else -> MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = Modifier
            .weight(spec.weight)
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .pointerInput(spec.label, spec.repeatable, onActivate) {
                if (spec.repeatable) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: continue
                            down.consume()
                            pressed = true
                            onActivate()
                            val repeatJob: Job = scope.launch {
                                delay(360L)
                                while (isActive) {
                                    onActivate()
                                    delay(65L)
                                }
                            }
                            while (true) {
                                val ev = awaitPointerEvent()
                                val stillPressed = ev.changes.any { it.id == down.id && it.pressed }
                                if (!stillPressed) break
                            }
                            repeatJob.cancel()
                            pressed = false
                        }
                    }
                } else {
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            val released = tryAwaitRelease()
                            pressed = false
                            if (released) {
                                onActivate()
                            }
                        }
                    )
                }
            }
            .padding(horizontal = 3.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (spec.subLabel != null && !compact) {
                Text(
                    text = spec.subLabel,
                    fontSize = 8.sp,
                    lineHeight = 9.sp,
                    color = ControllerPalette.accentSoft().copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }
            Text(
                text = spec.label,
                fontSize = if (compact) 11.sp else 13.sp,
                fontWeight = if (spec.isAccent) FontWeight.SemiBold else FontWeight.Medium,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
    }
}

private fun buildKeyboardRows(mod: KeyboardModifierState): List<List<KeySpec>> {
    if (mod.symbolsLayer) {
        return listOf(
            listOf(
                KeySpec("Esc", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.ESCAPE), isAccent = true),
                KeySpec("F1", weight = 1f, action = KeyAction.SpecialKey(RemoteKeyCode.F1), isAccent = true),
                KeySpec("F2", weight = 1f, action = KeyAction.SpecialKey(RemoteKeyCode.F2), isAccent = true),
                KeySpec("F3", weight = 1f, action = KeyAction.SpecialKey(RemoteKeyCode.F3), isAccent = true),
                KeySpec("F4", weight = 1f, action = KeyAction.SpecialKey(RemoteKeyCode.F4), isAccent = true),
                KeySpec("F5", weight = 1f, action = KeyAction.SpecialKey(RemoteKeyCode.F5), isAccent = true),
                KeySpec("F6", weight = 1f, action = KeyAction.SpecialKey(RemoteKeyCode.F6), isAccent = true),
                KeySpec("F7", weight = 1f, action = KeyAction.SpecialKey(RemoteKeyCode.F7), isAccent = true),
                KeySpec("F8", weight = 1f, action = KeyAction.SpecialKey(RemoteKeyCode.F8), isAccent = true),
                KeySpec("F9", weight = 1f, action = KeyAction.SpecialKey(RemoteKeyCode.F9), isAccent = true),
                KeySpec("F10", weight = 1f, action = KeyAction.SpecialKey(RemoteKeyCode.F10), isAccent = true),
                KeySpec("Del", weight = 1.25f, action = KeyAction.SpecialKey(RemoteKeyCode.DELETE), isAccent = true, repeatable = true)
            ),
            listOf(
                KeySpec("Tab", weight = 1.2f, action = KeyAction.SpecialKey(RemoteKeyCode.TAB), isAccent = true),
                KeySpec("~", "`", action = KeyAction.CharKey("`", "~", RemoteKeyCode.GRAVE)),
                KeySpec("[", "{", action = KeyAction.CharKey("[", "{", RemoteKeyCode.LEFT_BRACKET)),
                KeySpec("]", "}", action = KeyAction.CharKey("]", "}", RemoteKeyCode.RIGHT_BRACKET)),
                KeySpec("\\", "|", action = KeyAction.CharKey("\\", "|", RemoteKeyCode.BACKSLASH)),
                KeySpec(";", ":", action = KeyAction.CharKey(";", ":", RemoteKeyCode.SEMICOLON)),
                KeySpec("'", "\"", action = KeyAction.CharKey("'", "\"", RemoteKeyCode.APOSTROPHE)),
                KeySpec("-", "_", action = KeyAction.CharKey("-", "_", RemoteKeyCode.MINUS)),
                KeySpec("=", "+", action = KeyAction.CharKey("=", "+", RemoteKeyCode.EQUALS)),
                KeySpec("Home", weight = 1.2f, action = KeyAction.SpecialKey(RemoteKeyCode.HOME_KEY), isAccent = true),
                KeySpec("⌫", weight = 1.4f, action = KeyAction.SpecialKey(RemoteKeyCode.BACKSPACE), isAccent = true, repeatable = true)
            ),
            listOf(
                KeySpec("All", weight = 1.25f, action = KeyAction.SpecialKey(RemoteKeyCode.SELECT_ALL), isAccent = true),
                KeySpec("Copy", weight = 1.25f, action = KeyAction.SpecialKey(RemoteKeyCode.COPY), isAccent = true),
                KeySpec("Paste", weight = 1.35f, action = KeyAction.SpecialKey(RemoteKeyCode.PASTE), isAccent = true),
                KeySpec("Cut", weight = 1.2f, action = KeyAction.SpecialKey(RemoteKeyCode.CUT), isAccent = true),
                KeySpec("Undo", weight = 1.25f, action = KeyAction.SpecialKey(RemoteKeyCode.UNDO), isAccent = true),
                KeySpec("PgUp", weight = 1.2f, action = KeyAction.SpecialKey(RemoteKeyCode.PAGE_UP), isAccent = true),
                KeySpec("PgDn", weight = 1.2f, action = KeyAction.SpecialKey(RemoteKeyCode.PAGE_DOWN), isAccent = true),
                KeySpec("End", weight = 1.2f, action = KeyAction.SpecialKey(RemoteKeyCode.END_KEY), isAccent = true),
                KeySpec("⏎", weight = 1.6f, action = KeyAction.SpecialKey(RemoteKeyCode.ENTER), isAccent = true)
            ),
            listOf(
                KeySpec("Back", weight = 1.35f, action = KeyAction.NavKey(NavigationType.BACK), isAccent = true),
                KeySpec("Home", weight = 1.35f, action = KeyAction.NavKey(NavigationType.HOME), isAccent = true),
                KeySpec("Recents", weight = 1.55f, action = KeyAction.NavKey(NavigationType.RECENT_APPS), isAccent = true),
                KeySpec("←", weight = 1.1f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_LEFT), isAccent = true, repeatable = true),
                KeySpec("↑", weight = 1.1f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_UP), isAccent = true, repeatable = true),
                KeySpec("↓", weight = 1.1f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_DOWN), isAccent = true, repeatable = true),
                KeySpec("→", weight = 1.1f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_RIGHT), isAccent = true, repeatable = true),
                KeySpec("ABC", weight = 1.45f, action = KeyAction.ToggleSymbols, isAccent = true)
            ),
            listOf(
                KeySpec("Ctrl", weight = 1.25f, action = KeyAction.ToggleCtrl, isAccent = true),
                KeySpec("Alt", weight = 1.15f, action = KeyAction.ToggleAlt, isAccent = true),
                KeySpec("Shift", weight = 1.3f, action = KeyAction.ToggleShift, isAccent = true),
                KeySpec("Space", weight = 4.2f, action = KeyAction.SpecialKey(RemoteKeyCode.SPACE)),
                KeySpec("Fn", weight = 1.15f, action = KeyAction.ToggleFn, isAccent = true),
                KeySpec("ABC", weight = 1.25f, action = KeyAction.ToggleSymbols, isAccent = true)
            )
        )
    }

    val upper = mod.effectiveShift
    fun ch(l: String, u: String, code: RemoteKeyCode, sub: String? = null, fnCode: RemoteKeyCode? = null) =
        KeySpec(
            label = if (mod.fn && sub != null) sub else if (upper) u else l,
            subLabel = if (!mod.fn) (sub ?: if (upper) l else u.takeIf { it != l.uppercase() }) else null,
            action = KeyAction.CharKey(l, u, code, fnCode, sub)
        )

    return listOf(
        // Row 1: Esc + 1..0 (with F1..F10 & symbols) + - + =
        listOf(
            KeySpec("Esc", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.ESCAPE), isAccent = true),
            ch("1", "!", RemoteKeyCode.KEY_1, "F1", RemoteKeyCode.F1),
            ch("2", "@", RemoteKeyCode.KEY_2, "F2", RemoteKeyCode.F2),
            ch("3", "#", RemoteKeyCode.KEY_3, "F3", RemoteKeyCode.F3),
            ch("4", "$", RemoteKeyCode.KEY_4, "F4", RemoteKeyCode.F4),
            ch("5", "%", RemoteKeyCode.KEY_5, "F5", RemoteKeyCode.F5),
            ch("6", "^", RemoteKeyCode.KEY_6, "F6", RemoteKeyCode.F6),
            ch("7", "&", RemoteKeyCode.KEY_7, "F7", RemoteKeyCode.F7),
            ch("8", "*", RemoteKeyCode.KEY_8, "F8", RemoteKeyCode.F8),
            ch("9", "(", RemoteKeyCode.KEY_9, "F9", RemoteKeyCode.F9),
            ch("0", ")", RemoteKeyCode.KEY_0, "F10", RemoteKeyCode.F10),
            ch("-", "_", RemoteKeyCode.MINUS, "F11", RemoteKeyCode.F11),
            ch("=", "+", RemoteKeyCode.EQUALS, "F12", RemoteKeyCode.F12)
        ),
        // Row 2: Tab + QWERTYUIOP + Backspace (mirrors reference image!)
        listOf(
            KeySpec("Tab", weight = 1.3f, action = KeyAction.SpecialKey(RemoteKeyCode.TAB), isAccent = true),
            ch("q", "Q", RemoteKeyCode.KEY_Q),
            ch("w", "W", RemoteKeyCode.KEY_W),
            ch("e", "E", RemoteKeyCode.KEY_E),
            ch("r", "R", RemoteKeyCode.KEY_R),
            ch("t", "T", RemoteKeyCode.KEY_T),
            ch("y", "Y", RemoteKeyCode.KEY_Y),
            ch("u", "U", RemoteKeyCode.KEY_U),
            ch("i", "I", RemoteKeyCode.KEY_I),
            ch("o", "O", RemoteKeyCode.KEY_O),
            ch("p", "P", RemoteKeyCode.KEY_P),
            KeySpec("⌫", weight = 1.55f, action = KeyAction.SpecialKey(RemoteKeyCode.BACKSPACE), isAccent = true, repeatable = true)
        ),
        // Row 3: Caps + ASDFGHJKL + Enter
        listOf(
            KeySpec("Caps", weight = 1.45f, action = KeyAction.ToggleCaps, isAccent = true),
            ch("a", "A", RemoteKeyCode.KEY_A),
            ch("s", "S", RemoteKeyCode.KEY_S),
            ch("d", "D", RemoteKeyCode.KEY_D),
            ch("f", "F", RemoteKeyCode.KEY_F),
            ch("g", "G", RemoteKeyCode.KEY_G),
            ch("h", "H", RemoteKeyCode.KEY_H),
            ch("j", "J", RemoteKeyCode.KEY_J),
            ch("k", "K", RemoteKeyCode.KEY_K),
            ch("l", "L", RemoteKeyCode.KEY_L),
            KeySpec("⏎", weight = 1.8f, action = KeyAction.SpecialKey(RemoteKeyCode.ENTER), isAccent = true)
        ),
        // Row 4: Shift + ZXCVBNM + , . /
        listOf(
            KeySpec("⇧", weight = 1.6f, action = KeyAction.ToggleShift, isAccent = true),
            ch("z", "Z", RemoteKeyCode.KEY_Z),
            ch("x", "X", RemoteKeyCode.KEY_X),
            ch("c", "C", RemoteKeyCode.KEY_C),
            ch("v", "V", RemoteKeyCode.KEY_V),
            ch("b", "B", RemoteKeyCode.KEY_B),
            ch("n", "N", RemoteKeyCode.KEY_N),
            ch("m", "M", RemoteKeyCode.KEY_M),
            ch(",", "<", RemoteKeyCode.COMMA),
            ch(".", ">", RemoteKeyCode.PERIOD),
            ch("/", "?", RemoteKeyCode.SLASH)
        ),
        // Row 5: Ctrl + Alt + Sym + Space + Arrow cluster + Fn
        listOf(
            KeySpec("Ctrl", weight = 1.2f, action = KeyAction.ToggleCtrl, isAccent = true),
            KeySpec("Alt", weight = 1.1f, action = KeyAction.ToggleAlt, isAccent = true),
            KeySpec("Sym", weight = 1.15f, action = KeyAction.ToggleSymbols, isAccent = true),
            KeySpec("Space", weight = 3.6f, action = KeyAction.SpecialKey(RemoteKeyCode.SPACE)),
            KeySpec("←", weight = 0.95f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_LEFT), isAccent = true, repeatable = true),
            KeySpec("↑", weight = 0.95f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_UP), isAccent = true, repeatable = true),
            KeySpec("↓", weight = 0.95f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_DOWN), isAccent = true, repeatable = true),
            KeySpec("→", weight = 0.95f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_RIGHT), isAccent = true, repeatable = true),
            KeySpec("Fn", weight = 1.1f, action = KeyAction.ToggleFn, isAccent = true)
        )
    )
}

