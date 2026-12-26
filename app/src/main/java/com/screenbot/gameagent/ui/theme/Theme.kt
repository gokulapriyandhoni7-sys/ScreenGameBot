package com.screenbot.gameagent.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0B0F17)
val SurfaceDark = Color(0xFF131B2A)
val SurfaceVariantDark = Color(0xFF1C273B)
val MintPrimary = Color(0xFF00E5A3)
val CyanSecondary = Color(0xFF38BDF8)
val AmberWarning = Color(0xFFF59E0B)
val RedDanger = Color(0xFFEF4444)
val TextPrimary = Color(0xFFF1F5F9)
val TextMuted = Color(0xFF94A3B8)

private val ScreenAgentColorScheme = darkColorScheme(
    primary = MintPrimary,
    onPrimary = BgDark,
    secondary = CyanSecondary,
    onSecondary = BgDark,
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = TextMuted,
    error = RedDanger
)

@Composable
fun ScreenAgentTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ScreenAgentColorScheme,
        content = content
    )
}
