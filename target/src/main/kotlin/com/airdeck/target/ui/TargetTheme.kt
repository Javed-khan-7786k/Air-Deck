package com.airdeck.target.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.airdeck.target.data.TargetThemeMode

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF59E0B),
    onPrimary = Color(0xFF14110B),
    secondary = Color(0xFF38BDF8),
    background = Color(0xFF0B0E14),
    surface = Color(0xFF131821),
    surfaceVariant = Color(0xFF1C2330),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF2B3548)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFD97706),
    onPrimary = Color.White,
    secondary = Color(0xFF0284C7),
    background = Color(0xFFF8FAFC),
    surface = Color.White,
    surfaceVariant = Color(0xFFF1F5F9),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1)
)

@Composable
fun AirDeckTargetTheme(
    themeMode: TargetThemeMode,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        TargetThemeMode.SYSTEM -> isSystemInDarkTheme()
        TargetThemeMode.DARK -> true
        TargetThemeMode.LIGHT -> false
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        content = content
    )
}

