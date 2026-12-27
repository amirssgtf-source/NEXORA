package com.gtf.nexora.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val NightBackground = Color(0xFF0B1020)
private val NightSurface = Color(0xFF121A2B)
private val DayBackground = Color(0xFFF5F7FC)
private val DaySurface = Color(0xFFFFFFFF)

private fun accentColor(name: String): Color = when (name) {
    "cyan" -> Color(0xFF20BFD0)
    "green" -> Color(0xFF20A878)
    "rose" -> Color(0xFFE36A9A)
    "amber" -> Color(0xFFD49A35)
    else -> Color(0xFF8B75FF)
}

@Composable
fun NexoraTheme(
    themeMode: String = "dark",
    accent: String = "violet",
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) {
        "light" -> false
        "system" -> systemDark
        else -> true
    }
    val primary = accentColor(accent)
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = primary,
            onPrimary = Color.White,
            secondary = Color(0xFF36D9C3),
            background = NightBackground,
            surface = NightSurface,
            onBackground = Color(0xFFF1F5FF),
            onSurface = Color(0xFFF1F5FF),
            surfaceVariant = Color(0xFF202B40),
            onSurfaceVariant = Color(0xFFA0AEC5)
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            secondary = Color(0xFF168D85),
            background = DayBackground,
            surface = DaySurface,
            onBackground = Color(0xFF1A2030),
            onSurface = Color(0xFF1A2030),
            surfaceVariant = Color(0xFFE9EDF5),
            onSurfaceVariant = Color(0xFF5F6B80)
        )
    }
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}
