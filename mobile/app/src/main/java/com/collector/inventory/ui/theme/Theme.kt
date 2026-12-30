package com.collector.inventory.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalRippleThemeConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

enum class ThemeMode(val storageValue: String, val label: String) {
    System("system", "Sistema"),
    Light("light", "Claro"),
    Dark("dark", "Escuro");

    companion object {
        fun fromStorage(value: String?): ThemeMode = entries.firstOrNull { it.storageValue == value } ?: System
    }
}

fun ThemeMode.isDark(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.System -> systemDark
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

data class ThemeController(val mode: ThemeMode, val onModeChange: (ThemeMode) -> Unit)

val LocalThemeController = staticCompositionLocalOf { ThemeController(ThemeMode.System) {} }

@Composable
fun CollectorTheme(
    mode: ThemeMode = ThemeMode.System,
    content: @Composable () -> Unit,
) {
    val darkTheme = mode.isDark(isSystemInDarkTheme())
    ProvideLayoutClass {
        CompositionLocalProvider(
            LocalCollectorColors provides if (darkTheme) DarkCollectorColors else LightCollectorColors,
            LocalRippleThemeConfiguration provides RippleDefaults.InsetFocusRingThemeConfiguration,
        ) {
            MaterialTheme(
                colorScheme = if (darkTheme) CollectorDarkColorScheme else CollectorLightColorScheme,
                typography = CollectorTypography,
                shapes = CollectorShapes,
                content = content,
            )
        }
    }
}
