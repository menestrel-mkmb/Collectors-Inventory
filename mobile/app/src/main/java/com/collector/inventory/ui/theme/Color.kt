package com.collector.inventory.ui.theme

import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

object CollectorPalette {
    val Bg = Color(0xFFF5F2EC)
    val Surface = Color(0xFFFFFFFF)
    val Surface2 = Color(0xFFECE7DD)
    val SurfaceLow = Color(0xFFFBF9F5)
    val SurfaceLowest = Color(0xFFFFFFFF)
    val SurfaceContainer = Color(0xFFF5F2EC)
    val SurfaceHigh = Color(0xFFE4DED2)
    val SurfaceHighest = Color(0xFFE4DED2)
    val Border = Color(0xFFD6D0C4)
    val BorderStrong = Color(0xFF8A8478)
    val Text = Color(0xFF1C1B18)
    val TextMuted = Color(0xFF5A564D)
    val Placeholder = Color(0xFF6B665B)
    val Disabled = Color(0xFF746E62)
    val Accent = Color(0xFF1F4D46)
    val AccentHover = Color(0xFF173C36)
    val AccentSoft = Color(0xFFE3EEEA)
    val OnAccent = Color(0xFFFFFFFF)
    val Success = Color(0xFF2E6B3F)
    val Warning = Color(0xFF8A5A00)
    val Danger = Color(0xFFA3241C)
    val DangerHover = Color(0xFF7E1B15)
    val DangerBg = Color(0xFFFBEAE8)
    val Focus = Color(0xFF1F4D46)
    val Scrim = Color(0x66000000)
}

val CollectorColorScheme = lightColorScheme(
    primary = CollectorPalette.Accent,
    onPrimary = CollectorPalette.OnAccent,
    primaryContainer = CollectorPalette.AccentSoft,
    onPrimaryContainer = CollectorPalette.AccentHover,
    inversePrimary = CollectorPalette.AccentSoft,
    secondary = CollectorPalette.TextMuted,
    onSecondary = CollectorPalette.OnAccent,
    secondaryContainer = CollectorPalette.Surface2,
    onSecondaryContainer = CollectorPalette.Text,
    tertiary = CollectorPalette.TextMuted,
    onTertiary = CollectorPalette.OnAccent,
    tertiaryContainer = CollectorPalette.Surface2,
    onTertiaryContainer = CollectorPalette.Text,
    background = CollectorPalette.Bg,
    onBackground = CollectorPalette.Text,
    surface = CollectorPalette.Surface,
    onSurface = CollectorPalette.Text,
    surfaceVariant = CollectorPalette.Surface2,
    onSurfaceVariant = CollectorPalette.TextMuted,
    surfaceTint = CollectorPalette.Surface,
    inverseSurface = CollectorPalette.Text,
    inverseOnSurface = CollectorPalette.Bg,
    error = CollectorPalette.Danger,
    onError = CollectorPalette.OnAccent,
    errorContainer = CollectorPalette.DangerBg,
    onErrorContainer = CollectorPalette.DangerHover,
    outline = CollectorPalette.BorderStrong,
    outlineVariant = CollectorPalette.Border,
    scrim = CollectorPalette.Scrim,
    surfaceBright = CollectorPalette.Surface,
    surfaceDim = CollectorPalette.Bg,
    surfaceContainer = CollectorPalette.SurfaceContainer,
    surfaceContainerHigh = CollectorPalette.SurfaceHigh,
    surfaceContainerHighest = CollectorPalette.SurfaceHighest,
    surfaceContainerLow = CollectorPalette.SurfaceLow,
    surfaceContainerLowest = CollectorPalette.SurfaceLowest,
)

@Immutable
data class CollectorColors(
    val success: Color = CollectorPalette.Success,
    val warning: Color = CollectorPalette.Warning,
    val disabled: Color = CollectorPalette.Disabled,
    val placeholder: Color = CollectorPalette.Placeholder,
    val focus: Color = CollectorPalette.Focus,
    val skeleton: Color = CollectorPalette.Surface2,
)

val LocalCollectorColors = staticCompositionLocalOf { CollectorColors() }
