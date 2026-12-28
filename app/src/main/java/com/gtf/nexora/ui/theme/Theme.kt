package com.gtf.nexora.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private data class NexoraPalette(
    val primary: Color, val secondary: Color, val darkBackground: Color,
    val darkSurface: Color, val darkSurfaceVariant: Color, val lightBackground: Color,
    val lightSurface: Color, val lightSurfaceVariant: Color
)

private fun palette(name: String): NexoraPalette = when (name) {
    "navy" -> NexoraPalette(Color(0xFF80A9FF), Color(0xFF8CD8E8), Color(0xFF0A1426), Color(0xFF111F35), Color(0xFF1D304B), Color(0xFFF2F6FF), Color(0xFFFFFFFF), Color(0xFFE4ECF9))
    "ocean" -> NexoraPalette(Color(0xFF35B9D6), Color(0xFF78DCCB), Color(0xFF071923), Color(0xFF0D2632), Color(0xFF163A49), Color(0xFFEEF9FC), Color(0xFFFFFFFF), Color(0xFFDCEFF4))
    "emerald" -> NexoraPalette(Color(0xFF54C795), Color(0xFFA6DDBA), Color(0xFF0B1915), Color(0xFF142820), Color(0xFF203A2E), Color(0xFFF0F8F2), Color(0xFFFFFFFF), Color(0xFFE0EEE4))
    "lavender" -> NexoraPalette(Color(0xFFAA91F5), Color(0xFFD1B9FF), Color(0xFF171329), Color(0xFF211C38), Color(0xFF30294B), Color(0xFFF6F2FF), Color(0xFFFFFFFF), Color(0xFFEAE3FA))
    "rose" -> NexoraPalette(Color(0xFFE58BB5), Color(0xFFF2B7A7), Color(0xFF21131D), Color(0xFF301D2B), Color(0xFF432A3B), Color(0xFFFFF3F7), Color(0xFFFFFFFF), Color(0xFFF6E2EA))
    "sunset" -> NexoraPalette(Color(0xFFFF9A69), Color(0xFFFFC078), Color(0xFF21150F), Color(0xFF332116), Color(0xFF493020), Color(0xFFFFF5EF), Color(0xFFFFFFFF), Color(0xFFF8E7DC))
    "arctic" -> NexoraPalette(Color(0xFF4F9ED8), Color(0xFF78C9E8), Color(0xFF101D2B), Color(0xFF182B3D), Color(0xFF263D52), Color(0xFFF0F8FF), Color(0xFFFFFFFF), Color(0xFFDDECF8))
    "white" -> NexoraPalette(Color(0xFF4C61B6), Color(0xFF617A9E), Color(0xFF171B26), Color(0xFF222A38), Color(0xFF303A4B), Color(0xFFFFFFFF), Color(0xFFFFFFFF), Color(0xFFF1F3F7))
    "graphite" -> NexoraPalette(Color(0xFFB2BBC9), Color(0xFF8DA0B8), Color(0xFF15181E), Color(0xFF20252D), Color(0xFF303741), Color(0xFFF1F3F6), Color(0xFFFFFFFF), Color(0xFFE3E7ED))
    "amoled" -> NexoraPalette(Color(0xFF9B8CFF), Color(0xFF53D9C5), Color(0xFF000000), Color(0xFF080808), Color(0xFF191919), Color(0xFFF4F4F7), Color(0xFFFFFFFF), Color(0xFFE9E9EF))
    "aurora" -> NexoraPalette(Color(0xFF83A7FF), Color(0xFF62DCC5), Color(0xFF101426), Color(0xFF1B2340), Color(0xFF293452), Color(0xFFF3F5FF), Color(0xFFFFFFFF), Color(0xFFE5EAFB))
    else -> NexoraPalette(Color(0xFF9A8BFF), Color(0xFF54D6C5), Color(0xFF0B1020), Color(0xFF141B2D), Color(0xFF232D43), Color(0xFFF4F5FB), Color(0xFFFFFFFF), Color(0xFFE7EAF3))
}

@Composable
fun NexoraTheme(
    themeMode: String = "dark",
    accent: String = "midnight",
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (themeMode) { "light" -> false; "system" -> systemDark; else -> true }
    val p = palette(accent)
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = p.primary, onPrimary = Color(0xFF10121A),
            secondary = p.secondary, onSecondary = Color(0xFF082019),
            background = p.darkBackground, surface = p.darkSurface,
            surfaceVariant = p.darkSurfaceVariant,
            onBackground = Color(0xFFF3F5FC), onSurface = Color(0xFFF3F5FC),
            onSurfaceVariant = Color(0xFFADB8CA), outline = Color(0xFF354155),
            error = Color(0xFFFF8B96)
        )
    } else {
        lightColorScheme(
            primary = p.primary, onPrimary = Color.White,
            secondary = p.secondary, onSecondary = Color(0xFF10251F),
            background = p.lightBackground, surface = p.lightSurface,
            surfaceVariant = p.lightSurfaceVariant,
            onBackground = Color(0xFF1D2635), onSurface = Color(0xFF1D2635),
            onSurfaceVariant = Color(0xFF657186), outline = Color(0xFFD7DDE8),
            error = Color(0xFFB3263D)
        )
    }
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}
