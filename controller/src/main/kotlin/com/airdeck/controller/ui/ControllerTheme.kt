package com.airdeck.controller.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.airdeck.controller.data.ControllerThemeMode

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFF59E0B),
    onPrimary = Color(0xFF161108),
    secondary = Color(0xFF38BDF8),
    background = Color(0xFF090B0F),
    surface = Color(0xFF12161E),
    surfaceVariant = Color(0xFF1A202C),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF283142)
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFFD97706),
    onPrimary = Color.White,
    secondary = Color(0xFF0284C7),
    background = Color(0xFFEEF2F6),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE2E8F0),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1)
)

object ControllerPalette {
    @Composable
    fun chassisSurface(): Color =
        if (isDark()) Color(0xFF0E1218) else Color(0xFFE2E8F0)

    @Composable
    fun chassisBorder(): Color =
        if (isDark()) Color(0xFF232B39) else Color(0xFFCBD5E1)

    @Composable
    fun keySurface(): Color =
        if (isDark()) Color(0xFF171C26) else Color(0xFFFFFFFF)

    @Composable
    fun modifierKeySurface(): Color =
        if (isDark()) Color(0xFF1D2432) else Color(0xFFF1F5F9)

    @Composable
    fun keyBorder(): Color =
        if (isDark()) Color(0xFF293244) else Color(0xFFCBD5E1)

    @Composable
    fun touchpadSurface(): Color =
        if (isDark()) Color(0xFF06080B) else Color(0xFFF8FAFC)

    @Composable
    fun accent(): Color = MaterialTheme.colorScheme.primary

    @Composable
    fun accentSoft(): Color =
        if (isDark()) Color(0xFFFBBF24) else Color(0xFFB45309)

    @Composable
    private fun isDark(): Boolean = MaterialTheme.colorScheme.background.red < 0.2f
}

@Composable
fun AirDeckControllerTheme(
    themeMode: ControllerThemeMode,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ControllerThemeMode.DARK -> true
        ControllerThemeMode.LIGHT -> false
        ControllerThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) DarkScheme else LightScheme,
        content = content
    )
}

