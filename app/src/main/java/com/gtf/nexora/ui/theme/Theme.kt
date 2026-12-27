package com.gtf.nexora.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF8B75FF),
    onPrimary = Color.White,
    secondary = Color(0xFF36D9C3),
    background = Color(0xFF090D18),
    surface = Color(0xFF0D1423),
    onBackground = Color(0xFFF1F5FF),
    onSurface = Color(0xFFF1F5FF),
    surfaceVariant = Color(0xFF17243A),
    onSurfaceVariant = Color(0xFF8D9DB8)
)

@Composable
fun NexoraTheme(
    darkTheme: Boolean = true, // default dark for NEXORA
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography(),
        content = content
    )
}
