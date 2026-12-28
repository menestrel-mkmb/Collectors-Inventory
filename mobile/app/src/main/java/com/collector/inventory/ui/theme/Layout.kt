package com.collector.inventory.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration

enum class LayoutClass { Compact, CompactHeight, Medium, Expanded }

val LocalLayoutClass = staticCompositionLocalOf { LayoutClass.Compact }

@Composable
fun ProvideLayoutClass(content: @Composable () -> Unit) {
    val configuration = LocalConfiguration.current
    val layout = when {
        configuration.screenHeightDp < 480 -> LayoutClass.CompactHeight
        configuration.screenWidthDp < 600 -> LayoutClass.Compact
        configuration.screenWidthDp < 840 -> LayoutClass.Medium
        else -> LayoutClass.Expanded
    }
    CompositionLocalProvider(LocalLayoutClass provides layout, content = content)
}
