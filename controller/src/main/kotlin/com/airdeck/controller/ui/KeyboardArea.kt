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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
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

private enum class KeyboardFormFactor {
    WIDE_FULL,
    LANDSCAPE_SPLIT,
    PORTRAIT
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

    data class ComboKey(
        val keyCode: RemoteKeyCode,
        val modifiers: ModifierMask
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
    val isCodingSymbol: Boolean = false,
    val repeatable: Boolean = false
)

private data class KeyRowSpec(
    val keys: List<KeySpec>,
    val rowWeight: Float = 1f
)

@Composable
fun KeyboardArea(
    modifier: Modifier = Modifier,
    codingBarEnabled: Boolean = true,
    hapticsEnabled: Boolean,
    onTextInput: (String, ModifierMask) -> Unit,
    onKeyPress: (RemoteKeyCode, ModifierMask) -> Unit,
    onNavigation: (NavigationType) -> Unit
) {
    var modState by remember { mutableStateOf(KeyboardModifierState()) }
    val haptic = LocalHapticFeedback.current

    fun clearOneShotModifiers() {
        if (modState.shift || modState.ctrl || modState.alt) {
            modState = modState.copy(shift = false, ctrl = false, alt = false)
        }
    }

    fun dispatchKey(spec: KeySpec, isLongPressAlt: Boolean = false) {
        if (hapticsEnabled) {
            haptic.performHapticFeedback(
                if (isLongPressAlt) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove
            )
        }
        when (val a = spec.action) {
            KeyAction.ToggleShift -> modState = modState.copy(shift = !modState.shift)
            KeyAction.ToggleCaps -> modState = modState.copy(capsLock = !modState.capsLock)
            KeyAction.ToggleCtrl -> modState = modState.copy(ctrl = !modState.ctrl)
            KeyAction.ToggleAlt -> modState = modState.copy(alt = !modState.alt)
            KeyAction.ToggleFn -> modState = modState.copy(fn = !modState.fn)
            KeyAction.ToggleSymbols -> modState = modState.copy(symbolsLayer = !modState.symbolsLayer)
            is KeyAction.NavKey -> onNavigation(a.nav)
            is KeyAction.ComboKey -> {
                onKeyPress(a.keyCode, a.modifiers)
                clearOneShotModifiers()
            }
            is KeyAction.SpecialKey -> {
                val code = if (modState.fn && a.fnKeyCode != null) a.fnKeyCode else a.keyCode
                onKeyPress(code, modState.toMask())
                clearOneShotModifiers()
            }
            is KeyAction.CharKey -> {
                if (isLongPressAlt) {
                    onTextInput(a.upper, ModifierMask(shift = a.upper != a.lower))
                    clearOneShotModifiers()
                } else if (modState.fn && a.fnKeyCode != null) {
                    onKeyPress(a.fnKeyCode, modState.toMask())
                    clearOneShotModifiers()
                } else if (modState.ctrl || modState.alt) {
                    onKeyPress(a.keyCode, modState.toMask())
                    clearOneShotModifiers()
                } else {
                    val ch = if (modState.effectiveShift) a.upper else a.lower
                    onTextInput(ch, ModifierMask(shift = modState.effectiveShift))
                    clearOneShotModifiers()
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(ControllerPalette.chassisSurface())
            .border(1.dp, ControllerPalette.chassisBorder(), RoundedCornerShape(14.dp))
            .padding(4.dp)
    ) {
        val formFactor = when {
            maxWidth >= 680.dp -> KeyboardFormFactor.WIDE_FULL
            maxWidth < 460.dp -> KeyboardFormFactor.PORTRAIT
            else -> KeyboardFormFactor.LANDSCAPE_SPLIT
        }
        val compactHeight = maxHeight < 215.dp
        val rowSpacing: Dp = if (compactHeight) 3.dp else 5.dp
        val keySpacing: Dp = when (formFactor) {
            KeyboardFormFactor.WIDE_FULL -> 5.dp
            KeyboardFormFactor.LANDSCAPE_SPLIT -> 4.dp
            KeyboardFormFactor.PORTRAIT -> 3.dp
        }
        val primaryTextSize: TextUnit = when {
            formFactor == KeyboardFormFactor.WIDE_FULL && !compactHeight -> 16.sp
            compactHeight -> 13.sp
            else -> 15.sp
        }
        val accentTextSize: TextUnit = when {
            formFactor == KeyboardFormFactor.WIDE_FULL -> 12.sp
            formFactor == KeyboardFormFactor.PORTRAIT -> 10.sp
            else -> 11.sp
        }

        val rows = remember(modState, formFactor, codingBarEnabled) {
            buildKeyboardRows(modState, formFactor, codingBarEnabled)
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(rowSpacing)
        ) {
            rows.forEach { rowSpec ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(rowSpec.rowWeight),
                    horizontalArrangement = Arrangement.spacedBy(keySpacing)
                ) {
                    rowSpec.keys.forEach { key ->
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
                            primaryTextSize = primaryTextSize,
                            accentTextSize = accentTextSize,
                            onActivate = { alt -> dispatchKey(key, isLongPressAlt = alt) }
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
    primaryTextSize: TextUnit,
    accentTextSize: TextUnit,
    onActivate: (isLongPressAlt: Boolean) -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val hasLongPressAlt = !spec.repeatable &&
        spec.action is KeyAction.CharKey &&
        spec.action.upper != spec.action.lower

    val bgColor = when {
        pressed -> ControllerPalette.accent().copy(alpha = 0.30f)
        isToggledOn -> ControllerPalette.accent().copy(alpha = 0.22f)
        spec.isCodingSymbol -> ControllerPalette.modifierKeySurface()
        spec.isAccent -> ControllerPalette.modifierKeySurface()
        else -> ControllerPalette.keySurface()
    }
    val borderColor = when {
        pressed || isToggledOn -> ControllerPalette.accent()
        else -> ControllerPalette.keyBorder()
    }
    val labelColor = when {
        isToggledOn || pressed -> ControllerPalette.accent()
        spec.isCodingSymbol -> ControllerPalette.accentSoft()
        spec.isAccent -> ControllerPalette.accentSoft()
        else -> MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = Modifier
            .weight(spec.weight)
            .fillMaxHeight()
            .clip(RoundedCornerShape(9.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(9.dp))
            .pointerInput(spec.label, spec.repeatable, hasLongPressAlt, onActivate) {
                if (spec.repeatable) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitPointerEvent().changes.firstOrNull { it.pressed } ?: continue
                            down.consume()
                            pressed = true
                            onActivate(false)
                            val repeatJob: Job = scope.launch {
                                delay(340L)
                                while (isActive) {
                                    onActivate(false)
                                    delay(60L)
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
                            var longPressTriggered = false
                            val altJob = if (hasLongPressAlt) {
                                scope.launch {
                                    delay(310L)
                                    longPressTriggered = true
                                    onActivate(true)
                                }
                            } else {
                                null
                            }
                            val released = tryAwaitRelease()
                            altJob?.cancel()
                            pressed = false
                            if (released && !longPressTriggered) {
                                onActivate(false)
                            }
                        }
                    )
                }
            }
            .padding(horizontal = 2.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        if (spec.subLabel != null && !compact) {
            Text(
                text = spec.subLabel,
                fontSize = 8.5.sp,
                lineHeight = 9.sp,
                fontFamily = FontFamily.Monospace,
                color = ControllerPalette.accentSoft().copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 1.dp, end = 3.dp)
            )
        }
        Text(
            text = spec.label,
            fontSize = if (spec.isAccent && spec.label.length > 1) accentTextSize else primaryTextSize,
            fontFamily = if (spec.isCodingSymbol) FontFamily.Monospace else FontFamily.Default,
            fontWeight = if (spec.isAccent || spec.isCodingSymbol) FontWeight.SemiBold else FontWeight.Medium,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Clip
        )
    }
}

private fun sym(ch: String, code: RemoteKeyCode, weight: Float = 1f) = KeySpec(
    label = ch,
    weight = weight,
    action = KeyAction.CharKey(
        lower = ch,
        upper = ch,
        keyCode = code
    ),
    isCodingSymbol = true
)

private fun buildCodingToolbarRow(formFactor: KeyboardFormFactor): KeyRowSpec {
    val keys = when (formFactor) {
        KeyboardFormFactor.WIDE_FULL -> listOf(
            KeySpec("Esc", weight = 1.2f, action = KeyAction.SpecialKey(RemoteKeyCode.ESCAPE), isAccent = true),
            sym("{", RemoteKeyCode.LEFT_BRACKET),
            sym("}", RemoteKeyCode.RIGHT_BRACKET),
            sym("[", RemoteKeyCode.LEFT_BRACKET),
            sym("]", RemoteKeyCode.RIGHT_BRACKET),
            sym("(", RemoteKeyCode.KEY_9),
            sym(")", RemoteKeyCode.KEY_0),
            sym(";", RemoteKeyCode.SEMICOLON),
            sym(":", RemoteKeyCode.SEMICOLON),
            sym("'", RemoteKeyCode.APOSTROPHE),
            sym("\"", RemoteKeyCode.APOSTROPHE),
            sym("/", RemoteKeyCode.SLASH),
            sym("\\", RemoteKeyCode.BACKSLASH),
            sym("|", RemoteKeyCode.BACKSLASH),
            sym("~", RemoteKeyCode.GRAVE),
            sym("`", RemoteKeyCode.GRAVE),
            KeySpec("Home", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.HOME_KEY), isAccent = true),
            KeySpec("End", weight = 1.1f, action = KeyAction.SpecialKey(RemoteKeyCode.END_KEY), isAccent = true)
        )

        KeyboardFormFactor.LANDSCAPE_SPLIT -> listOf(
            KeySpec("Esc", weight = 1.2f, action = KeyAction.SpecialKey(RemoteKeyCode.ESCAPE), isAccent = true),
            sym("{", RemoteKeyCode.LEFT_BRACKET),
            sym("}", RemoteKeyCode.RIGHT_BRACKET),
            sym("[", RemoteKeyCode.LEFT_BRACKET),
            sym("]", RemoteKeyCode.RIGHT_BRACKET),
            sym("(", RemoteKeyCode.KEY_9),
            sym(")", RemoteKeyCode.KEY_0),
            sym(";", RemoteKeyCode.SEMICOLON),
            sym(":", RemoteKeyCode.SEMICOLON),
            sym("'", RemoteKeyCode.APOSTROPHE),
            sym("\"", RemoteKeyCode.APOSTROPHE),
            sym("/", RemoteKeyCode.SLASH),
            sym("\\", RemoteKeyCode.BACKSLASH),
            sym("|", RemoteKeyCode.BACKSLASH),
            sym("_", RemoteKeyCode.MINUS),
            sym("`", RemoteKeyCode.GRAVE)
        )

        KeyboardFormFactor.PORTRAIT -> listOf(
            sym("{", RemoteKeyCode.LEFT_BRACKET),
            sym("}", RemoteKeyCode.RIGHT_BRACKET),
            sym("(", RemoteKeyCode.KEY_9),
            sym(")", RemoteKeyCode.KEY_0),
            sym("[", RemoteKeyCode.LEFT_BRACKET),
            sym("]", RemoteKeyCode.RIGHT_BRACKET),
            sym(";", RemoteKeyCode.SEMICOLON),
            sym(":", RemoteKeyCode.SEMICOLON),
            sym("'", RemoteKeyCode.APOSTROPHE),
            sym("\"", RemoteKeyCode.APOSTROPHE)
        )
    }
    return KeyRowSpec(keys = keys, rowWeight = 0.80f)
}

private fun buildKeyboardRows(
    mod: KeyboardModifierState,
    formFactor: KeyboardFormFactor,
    codingBarEnabled: Boolean
): List<KeyRowSpec> {
    if (mod.symbolsLayer) {
        return listOf(
            KeyRowSpec(
                listOf(
                    KeySpec("Esc", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.ESCAPE), isAccent = true),
                    KeySpec("F1", action = KeyAction.SpecialKey(RemoteKeyCode.F1), isAccent = true),
                    KeySpec("F2", action = KeyAction.SpecialKey(RemoteKeyCode.F2), isAccent = true),
                    KeySpec("F3", action = KeyAction.SpecialKey(RemoteKeyCode.F3), isAccent = true),
                    KeySpec("F4", action = KeyAction.SpecialKey(RemoteKeyCode.F4), isAccent = true),
                    KeySpec("F5", action = KeyAction.SpecialKey(RemoteKeyCode.F5), isAccent = true),
                    KeySpec("F6", action = KeyAction.SpecialKey(RemoteKeyCode.F6), isAccent = true),
                    KeySpec("F7", action = KeyAction.SpecialKey(RemoteKeyCode.F7), isAccent = true),
                    KeySpec("F8", action = KeyAction.SpecialKey(RemoteKeyCode.F8), isAccent = true),
                    KeySpec("F9", action = KeyAction.SpecialKey(RemoteKeyCode.F9), isAccent = true),
                    KeySpec("F10", action = KeyAction.SpecialKey(RemoteKeyCode.F10), isAccent = true),
                    KeySpec("F11", action = KeyAction.SpecialKey(RemoteKeyCode.F11), isAccent = true),
                    KeySpec("F12", action = KeyAction.SpecialKey(RemoteKeyCode.F12), isAccent = true),
                    KeySpec("Del", weight = 1.25f, action = KeyAction.SpecialKey(RemoteKeyCode.DELETE), isAccent = true, repeatable = true)
                )
            ),
            KeyRowSpec(
                listOf(
                    KeySpec("Tab", weight = 1.25f, action = KeyAction.SpecialKey(RemoteKeyCode.TAB), isAccent = true),
                    KeySpec("~", "`", action = KeyAction.CharKey("`", "~", RemoteKeyCode.GRAVE)),
                    KeySpec("[", "{", action = KeyAction.CharKey("[", "{", RemoteKeyCode.LEFT_BRACKET)),
                    KeySpec("]", "}", action = KeyAction.CharKey("]", "}", RemoteKeyCode.RIGHT_BRACKET)),
                    KeySpec("\\", "|", action = KeyAction.CharKey("\\", "|", RemoteKeyCode.BACKSLASH)),
                    KeySpec(";", ":", action = KeyAction.CharKey(";", ":", RemoteKeyCode.SEMICOLON)),
                    KeySpec("'", "\"", action = KeyAction.CharKey("'", "\"", RemoteKeyCode.APOSTROPHE)),
                    KeySpec("-", "_", action = KeyAction.CharKey("-", "_", RemoteKeyCode.MINUS)),
                    KeySpec("=", "+", action = KeyAction.CharKey("=", "+", RemoteKeyCode.EQUALS)),
                    KeySpec("Home", weight = 1.25f, action = KeyAction.SpecialKey(RemoteKeyCode.HOME_KEY), isAccent = true),
                    KeySpec("⌫", weight = 1.45f, action = KeyAction.SpecialKey(RemoteKeyCode.BACKSPACE), isAccent = true, repeatable = true)
                )
            ),
            KeyRowSpec(
                listOf(
                    KeySpec("All", weight = 1.15f, action = KeyAction.ComboKey(RemoteKeyCode.SELECT_ALL, ModifierMask(ctrl = true)), isAccent = true),
                    KeySpec("Copy", weight = 1.2f, action = KeyAction.ComboKey(RemoteKeyCode.COPY, ModifierMask(ctrl = true)), isAccent = true),
                    KeySpec("Paste", weight = 1.25f, action = KeyAction.ComboKey(RemoteKeyCode.PASTE, ModifierMask(ctrl = true)), isAccent = true),
                    KeySpec("Cut", weight = 1.15f, action = KeyAction.ComboKey(RemoteKeyCode.CUT, ModifierMask(ctrl = true)), isAccent = true),
                    KeySpec("Undo", weight = 1.2f, action = KeyAction.ComboKey(RemoteKeyCode.UNDO, ModifierMask(ctrl = true)), isAccent = true),
                    KeySpec("Save", weight = 1.2f, action = KeyAction.ComboKey(RemoteKeyCode.KEY_S, ModifierMask(ctrl = true)), isAccent = true),
                    KeySpec("Find", weight = 1.2f, action = KeyAction.ComboKey(RemoteKeyCode.KEY_F, ModifierMask(ctrl = true)), isAccent = true),
                    KeySpec("//", weight = 1.0f, action = KeyAction.ComboKey(RemoteKeyCode.SLASH, ModifierMask(ctrl = true)), isAccent = true),
                    KeySpec("End", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.END_KEY), isAccent = true),
                    KeySpec("⏎", weight = 1.5f, action = KeyAction.SpecialKey(RemoteKeyCode.ENTER), isAccent = true)
                )
            ),
            KeyRowSpec(
                listOf(
                    KeySpec("Back", weight = 1.25f, action = KeyAction.NavKey(NavigationType.BACK), isAccent = true),
                    KeySpec("Home", weight = 1.25f, action = KeyAction.NavKey(NavigationType.HOME), isAccent = true),
                    KeySpec("Recents", weight = 1.45f, action = KeyAction.NavKey(NavigationType.RECENT_APPS), isAccent = true),
                    KeySpec("PgUp", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.PAGE_UP), isAccent = true),
                    KeySpec("PgDn", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.PAGE_DOWN), isAccent = true),
                    KeySpec("←", weight = 1.0f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_LEFT), isAccent = true, repeatable = true),
                    KeySpec("↑", weight = 1.0f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_UP), isAccent = true, repeatable = true),
                    KeySpec("↓", weight = 1.0f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_DOWN), isAccent = true, repeatable = true),
                    KeySpec("→", weight = 1.0f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_RIGHT), isAccent = true, repeatable = true),
                    KeySpec("ABC", weight = 1.35f, action = KeyAction.ToggleSymbols, isAccent = true)
                )
            ),
            KeyRowSpec(
                listOf(
                    KeySpec("Ctrl", weight = 1.25f, action = KeyAction.ToggleCtrl, isAccent = true),
                    KeySpec("Alt", weight = 1.15f, action = KeyAction.ToggleAlt, isAccent = true),
                    KeySpec("Shift", weight = 1.3f, action = KeyAction.ToggleShift, isAccent = true),
                    KeySpec("Space", weight = 4.2f, action = KeyAction.SpecialKey(RemoteKeyCode.SPACE)),
                    KeySpec("Fn", weight = 1.15f, action = KeyAction.ToggleFn, isAccent = true),
                    KeySpec("ABC", weight = 1.25f, action = KeyAction.ToggleSymbols, isAccent = true)
                )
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

    val rows = mutableListOf<KeyRowSpec>()
    if (codingBarEnabled) {
        rows.add(buildCodingToolbarRow(formFactor))
    }

    when (formFactor) {
        KeyboardFormFactor.WIDE_FULL -> {
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec(
                            label = if (codingBarEnabled) "Tab" else "Esc",
                            weight = 1.35f,
                            action = KeyAction.SpecialKey(
                                if (codingBarEnabled) RemoteKeyCode.TAB else RemoteKeyCode.ESCAPE
                            ),
                            isAccent = true
                        ),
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
                        ch("=", "+", RemoteKeyCode.EQUALS, "F12", RemoteKeyCode.F12),
                        KeySpec("⌫", weight = 1.65f, action = KeyAction.SpecialKey(RemoteKeyCode.BACKSPACE), isAccent = true, repeatable = true)
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec("Tab", weight = 1.35f, action = KeyAction.SpecialKey(RemoteKeyCode.TAB), isAccent = true),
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
                        ch("[", "{", RemoteKeyCode.LEFT_BRACKET),
                        ch("]", "}", RemoteKeyCode.RIGHT_BRACKET),
                        KeySpec("Del", weight = 1.25f, action = KeyAction.SpecialKey(RemoteKeyCode.DELETE), isAccent = true, repeatable = true)
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec("Caps", weight = 1.55f, action = KeyAction.ToggleCaps, isAccent = true),
                        ch("a", "A", RemoteKeyCode.KEY_A),
                        ch("s", "S", RemoteKeyCode.KEY_S),
                        ch("d", "D", RemoteKeyCode.KEY_D),
                        ch("f", "F", RemoteKeyCode.KEY_F),
                        ch("g", "G", RemoteKeyCode.KEY_G),
                        ch("h", "H", RemoteKeyCode.KEY_H),
                        ch("j", "J", RemoteKeyCode.KEY_J),
                        ch("k", "K", RemoteKeyCode.KEY_K),
                        ch("l", "L", RemoteKeyCode.KEY_L),
                        ch(";", ":", RemoteKeyCode.SEMICOLON),
                        ch("'", "\"", RemoteKeyCode.APOSTROPHE),
                        KeySpec("⏎", weight = 1.9f, action = KeyAction.SpecialKey(RemoteKeyCode.ENTER), isAccent = true)
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec("⇧ Shift", weight = 1.85f, action = KeyAction.ToggleShift, isAccent = true),
                        ch("z", "Z", RemoteKeyCode.KEY_Z),
                        ch("x", "X", RemoteKeyCode.KEY_X),
                        ch("c", "C", RemoteKeyCode.KEY_C),
                        ch("v", "V", RemoteKeyCode.KEY_V),
                        ch("b", "B", RemoteKeyCode.KEY_B),
                        ch("n", "N", RemoteKeyCode.KEY_N),
                        ch("m", "M", RemoteKeyCode.KEY_M),
                        ch(",", "<", RemoteKeyCode.COMMA),
                        ch(".", ">", RemoteKeyCode.PERIOD),
                        ch("/", "?", RemoteKeyCode.SLASH),
                        KeySpec("↑", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_UP), isAccent = true, repeatable = true)
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec("Ctrl", weight = 1.3f, action = KeyAction.ToggleCtrl, isAccent = true),
                        KeySpec("Alt", weight = 1.15f, action = KeyAction.ToggleAlt, isAccent = true),
                        KeySpec("Sym", weight = 1.2f, action = KeyAction.ToggleSymbols, isAccent = true),
                        KeySpec("Fn", weight = 1.1f, action = KeyAction.ToggleFn, isAccent = true),
                        KeySpec("Copy", weight = 1.15f, action = KeyAction.ComboKey(RemoteKeyCode.COPY, ModifierMask(ctrl = true)), isAccent = true),
                        KeySpec("Paste", weight = 1.2f, action = KeyAction.ComboKey(RemoteKeyCode.PASTE, ModifierMask(ctrl = true)), isAccent = true),
                        KeySpec("Space", weight = 4.4f, action = KeyAction.SpecialKey(RemoteKeyCode.SPACE)),
                        KeySpec("←", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_LEFT), isAccent = true, repeatable = true),
                        KeySpec("↓", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_DOWN), isAccent = true, repeatable = true),
                        KeySpec("→", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_RIGHT), isAccent = true, repeatable = true)
                    )
                )
            )
        }

        KeyboardFormFactor.LANDSCAPE_SPLIT -> {
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec(
                            label = if (codingBarEnabled) "Tab" else "Esc",
                            weight = 1.2f,
                            action = KeyAction.SpecialKey(
                                if (codingBarEnabled) RemoteKeyCode.TAB else RemoteKeyCode.ESCAPE
                            ),
                            isAccent = true
                        ),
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
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec("Caps", weight = 1.35f, action = KeyAction.ToggleCaps, isAccent = true),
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
                        KeySpec("⌫", weight = 1.6f, action = KeyAction.SpecialKey(RemoteKeyCode.BACKSPACE), isAccent = true, repeatable = true)
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec("⇧", weight = 1.55f, action = KeyAction.ToggleShift, isAccent = true),
                        ch("a", "A", RemoteKeyCode.KEY_A),
                        ch("s", "S", RemoteKeyCode.KEY_S),
                        ch("d", "D", RemoteKeyCode.KEY_D),
                        ch("f", "F", RemoteKeyCode.KEY_F),
                        ch("g", "G", RemoteKeyCode.KEY_G),
                        ch("h", "H", RemoteKeyCode.KEY_H),
                        ch("j", "J", RemoteKeyCode.KEY_J),
                        ch("k", "K", RemoteKeyCode.KEY_K),
                        ch("l", "L", RemoteKeyCode.KEY_L),
                        KeySpec("⏎", weight = 1.85f, action = KeyAction.SpecialKey(RemoteKeyCode.ENTER), isAccent = true)
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec("Ctrl", weight = 1.35f, action = KeyAction.ToggleCtrl, isAccent = true),
                        ch("z", "Z", RemoteKeyCode.KEY_Z),
                        ch("x", "X", RemoteKeyCode.KEY_X),
                        ch("c", "C", RemoteKeyCode.KEY_C),
                        ch("v", "V", RemoteKeyCode.KEY_V),
                        ch("b", "B", RemoteKeyCode.KEY_B),
                        ch("n", "N", RemoteKeyCode.KEY_N),
                        ch("m", "M", RemoteKeyCode.KEY_M),
                        ch(",", "<", RemoteKeyCode.COMMA),
                        ch(".", ">", RemoteKeyCode.PERIOD),
                        ch("/", "?", RemoteKeyCode.SLASH),
                        KeySpec("Del", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.DELETE), isAccent = true, repeatable = true)
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec("Alt", weight = 1.15f, action = KeyAction.ToggleAlt, isAccent = true),
                        KeySpec("Sym", weight = 1.2f, action = KeyAction.ToggleSymbols, isAccent = true),
                        KeySpec("Fn", weight = 1.1f, action = KeyAction.ToggleFn, isAccent = true),
                        KeySpec("Space", weight = 4.1f, action = KeyAction.SpecialKey(RemoteKeyCode.SPACE)),
                        KeySpec("←", weight = 1.0f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_LEFT), isAccent = true, repeatable = true),
                        KeySpec("↑", weight = 1.0f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_UP), isAccent = true, repeatable = true),
                        KeySpec("↓", weight = 1.0f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_DOWN), isAccent = true, repeatable = true),
                        KeySpec("→", weight = 1.0f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_RIGHT), isAccent = true, repeatable = true)
                    )
                )
            )
        }

        KeyboardFormFactor.PORTRAIT -> {
            rows.add(
                KeyRowSpec(
                    listOf(
                        ch("1", "!", RemoteKeyCode.KEY_1, "F1", RemoteKeyCode.F1),
                        ch("2", "@", RemoteKeyCode.KEY_2, "F2", RemoteKeyCode.F2),
                        ch("3", "#", RemoteKeyCode.KEY_3, "F3", RemoteKeyCode.F3),
                        ch("4", "$", RemoteKeyCode.KEY_4, "F4", RemoteKeyCode.F4),
                        ch("5", "%", RemoteKeyCode.KEY_5, "F5", RemoteKeyCode.F5),
                        ch("6", "^", RemoteKeyCode.KEY_6, "F6", RemoteKeyCode.F6),
                        ch("7", "&", RemoteKeyCode.KEY_7, "F7", RemoteKeyCode.F7),
                        ch("8", "*", RemoteKeyCode.KEY_8, "F8", RemoteKeyCode.F8),
                        ch("9", "(", RemoteKeyCode.KEY_9, "F9", RemoteKeyCode.F9),
                        ch("0", ")", RemoteKeyCode.KEY_0, "F10", RemoteKeyCode.F10)
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        ch("q", "Q", RemoteKeyCode.KEY_Q),
                        ch("w", "W", RemoteKeyCode.KEY_W),
                        ch("e", "E", RemoteKeyCode.KEY_E),
                        ch("r", "R", RemoteKeyCode.KEY_R),
                        ch("t", "T", RemoteKeyCode.KEY_T),
                        ch("y", "Y", RemoteKeyCode.KEY_Y),
                        ch("u", "U", RemoteKeyCode.KEY_U),
                        ch("i", "I", RemoteKeyCode.KEY_I),
                        ch("o", "O", RemoteKeyCode.KEY_O),
                        ch("p", "P", RemoteKeyCode.KEY_P)
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        ch("a", "A", RemoteKeyCode.KEY_A),
                        ch("s", "S", RemoteKeyCode.KEY_S),
                        ch("d", "D", RemoteKeyCode.KEY_D),
                        ch("f", "F", RemoteKeyCode.KEY_F),
                        ch("g", "G", RemoteKeyCode.KEY_G),
                        ch("h", "H", RemoteKeyCode.KEY_H),
                        ch("j", "J", RemoteKeyCode.KEY_J),
                        ch("k", "K", RemoteKeyCode.KEY_K),
                        ch("l", "L", RemoteKeyCode.KEY_L),
                        ch("/", "?", RemoteKeyCode.SLASH)
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec("⇧", weight = 1.35f, action = KeyAction.ToggleShift, isAccent = true),
                        ch("z", "Z", RemoteKeyCode.KEY_Z),
                        ch("x", "X", RemoteKeyCode.KEY_X),
                        ch("c", "C", RemoteKeyCode.KEY_C),
                        ch("v", "V", RemoteKeyCode.KEY_V),
                        ch("b", "B", RemoteKeyCode.KEY_B),
                        ch("n", "N", RemoteKeyCode.KEY_N),
                        ch("m", "M", RemoteKeyCode.KEY_M),
                        ch(",", "<", RemoteKeyCode.COMMA),
                        ch(".", ">", RemoteKeyCode.PERIOD),
                        KeySpec("⌫", weight = 1.45f, action = KeyAction.SpecialKey(RemoteKeyCode.BACKSPACE), isAccent = true, repeatable = true)
                    )
                )
            )
            rows.add(
                KeyRowSpec(
                    listOf(
                        KeySpec("Tab", weight = 1.15f, action = KeyAction.SpecialKey(RemoteKeyCode.TAB), isAccent = true),
                        KeySpec("Ctrl", weight = 1.15f, action = KeyAction.ToggleCtrl, isAccent = true),
                        KeySpec("Sym", weight = 1.15f, action = KeyAction.ToggleSymbols, isAccent = true),
                        KeySpec("Space", weight = 2.8f, action = KeyAction.SpecialKey(RemoteKeyCode.SPACE)),
                        KeySpec("←", weight = 0.9f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_LEFT), isAccent = true, repeatable = true),
                        KeySpec("↑", weight = 0.9f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_UP), isAccent = true, repeatable = true),
                        KeySpec("↓", weight = 0.9f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_DOWN), isAccent = true, repeatable = true),
                        KeySpec("→", weight = 0.9f, action = KeyAction.SpecialKey(RemoteKeyCode.ARROW_RIGHT), isAccent = true, repeatable = true),
                        KeySpec("⏎", weight = 1.35f, action = KeyAction.SpecialKey(RemoteKeyCode.ENTER), isAccent = true)
                    )
                )
            )
        }
    }

    return rows
}
