package com.collector.inventory.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** MINSTREL primitives: Nord palette. Components never read these directly. */
object Nord {
    val nord0 = Color(0xFF2E3440)
    val nord1 = Color(0xFF3B4252)
    val nord2 = Color(0xFF434C5E)
    val nord3 = Color(0xFF4C566A)
    val nord4 = Color(0xFFD8DEE9)
    val nord5 = Color(0xFFE5E9F0)
    val nord6 = Color(0xFFECEFF4)
    val nord7 = Color(0xFF8FBCBB)
    val nord8 = Color(0xFF88C0D0)
    val nord9 = Color(0xFF81A1C1)
    val nord10 = Color(0xFF5E81AC)
    val nord11 = Color(0xFFBF616A)
    val nord12 = Color(0xFFD08770)
    val nord13 = Color(0xFFEBCB8B)
    val nord14 = Color(0xFFA3BE8C)
    val nord15 = Color(0xFFB48EAD)
}

val CollectorLightColorScheme = lightColorScheme(
    primary = Color(0xFF3E5C8A),
    onPrimary = Nord.nord6,
    primaryContainer = Color(0xFFE4EBF4),
    onPrimaryContainer = Color(0xFF2F4A73),
    inversePrimary = Nord.nord8,
    secondary = Nord.nord2,
    onSecondary = Nord.nord6,
    secondaryContainer = Nord.nord5,
    onSecondaryContainer = Nord.nord0,
    tertiary = Color(0xFF3E5C8A),
    onTertiary = Nord.nord6,
    tertiaryContainer = Color(0xFFE4EBF4),
    onTertiaryContainer = Color(0xFF2F4A73),
    background = Nord.nord6,
    onBackground = Nord.nord0,
    surface = Color(0xFFFFFFFF),
    onSurface = Nord.nord1,
    surfaceVariant = Nord.nord5,
    onSurfaceVariant = Nord.nord3,
    surfaceTint = Color(0xFFFFFFFF),
    inverseSurface = Nord.nord0,
    inverseOnSurface = Nord.nord6,
    error = Color(0xFFA63D4A),
    onError = Nord.nord6,
    errorContainer = Color(0xFFF6E3E6),
    onErrorContainer = Color(0xFFA63D4A),
    outline = Nord.nord3,
    outlineVariant = Nord.nord4,
    scrim = Nord.nord0,
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Nord.nord6,
    surfaceContainer = Nord.nord6,
    surfaceContainerHigh = Nord.nord5,
    surfaceContainerHighest = Nord.nord5,
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    primaryFixed = Color(0xFF3E5C8A),
    primaryFixedDim = Color(0xFF35507A),
    onPrimaryFixed = Nord.nord6,
    onPrimaryFixedVariant = Color(0xFF2F4A73),
    secondaryFixed = Nord.nord5,
    secondaryFixedDim = Nord.nord4,
    onSecondaryFixed = Nord.nord0,
    onSecondaryFixedVariant = Nord.nord1,
    tertiaryFixed = Color(0xFFE4EBF4),
    tertiaryFixedDim = Nord.nord4,
    onTertiaryFixed = Color(0xFF2F4A73),
    onTertiaryFixedVariant = Color(0xFF2F4A73),
)

val CollectorDarkColorScheme = darkColorScheme(
    primary = Nord.nord8,
    onPrimary = Nord.nord0,
    primaryContainer = Color(0xFF2C3B45),
    onPrimaryContainer = Nord.nord8,
    inversePrimary = Color(0xFF3E5C8A),
    secondary = Nord.nord4,
    onSecondary = Nord.nord0,
    secondaryContainer = Nord.nord2,
    onSecondaryContainer = Nord.nord4,
    tertiary = Nord.nord8,
    onTertiary = Nord.nord0,
    tertiaryContainer = Color(0xFF2C3B45),
    onTertiaryContainer = Nord.nord8,
    background = Nord.nord0,
    onBackground = Nord.nord4,
    surface = Nord.nord1,
    onSurface = Nord.nord6,
    surfaceVariant = Nord.nord2,
    onSurfaceVariant = Color(0xFFB8C2D2),
    surfaceTint = Nord.nord1,
    inverseSurface = Nord.nord4,
    inverseOnSurface = Nord.nord0,
    error = Color(0xFFF0B0B5),
    onError = Nord.nord0,
    errorContainer = Color(0xFF412F33),
    onErrorContainer = Color(0xFFF0B0B5),
    outline = Color(0xFF9AA6B8),
    outlineVariant = Nord.nord3,
    scrim = Color(0xFF000000),
    surfaceBright = Nord.nord1,
    surfaceDim = Nord.nord0,
    surfaceContainer = Nord.nord0,
    surfaceContainerHigh = Nord.nord1,
    surfaceContainerHighest = Nord.nord2,
    surfaceContainerLow = Nord.nord0,
    surfaceContainerLowest = Nord.nord0,
    primaryFixed = Color(0xFF3E5C8A),
    primaryFixedDim = Color(0xFF35507A),
    onPrimaryFixed = Nord.nord6,
    onPrimaryFixedVariant = Color(0xFF2F4A73),
    secondaryFixed = Nord.nord5,
    secondaryFixedDim = Nord.nord4,
    onSecondaryFixed = Nord.nord0,
    onSecondaryFixedVariant = Nord.nord1,
    tertiaryFixed = Color(0xFFE4EBF4),
    tertiaryFixedDim = Nord.nord4,
    onTertiaryFixed = Color(0xFF2F4A73),
    onTertiaryFixedVariant = Color(0xFF2F4A73),
)

@Immutable
data class CollectorColors(
    val success: Color,
    val warning: Color,
    val disabled: Color,
    val placeholder: Color,
    val focus: Color,
    val skeleton: Color,
)

val LightCollectorColors = CollectorColors(
    success = Color(0xFF3F6B3A),
    warning = Color(0xFF7A5A12),
    disabled = Color(0xFF5F6C80),
    placeholder = Nord.nord3,
    focus = Color(0xFF3E5C8A),
    skeleton = Nord.nord5,
)

val DarkCollectorColors = CollectorColors(
    success = Nord.nord14,
    warning = Nord.nord13,
    disabled = Color(0xFF9AA6B8),
    placeholder = Color(0xFFB8C2D2),
    focus = Nord.nord8,
    skeleton = Nord.nord2,
)

val LocalCollectorColors = staticCompositionLocalOf { LightCollectorColors }
