package com.collector.inventory.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

@Composable
fun CollectorTheme(content: @Composable () -> Unit) {
    ProvideLayoutClass {
        CompositionLocalProvider(LocalCollectorColors provides CollectorColors()) {
            MaterialTheme(
                colorScheme = CollectorColorScheme,
                typography = CollectorTypography,
                shapes = CollectorShapes,
                content = content,
            )
        }
    }
}
