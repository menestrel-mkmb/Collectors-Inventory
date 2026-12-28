package com.collector.inventory

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.collector.inventory.ui.theme.CollectorColorScheme
import com.collector.inventory.ui.theme.CollectorPalette
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class TokenParityTest {
    private fun tokens(): Map<String, String> {
        val file = listOf(
            File("../../frontend/src/styles/tokens.css"),
            File("../frontend/src/styles/tokens.css"),
        ).firstOrNull { it.exists() } ?: error("tokens.css not found")
        return Regex("--([a-z0-9-]+):\\s*([^;]+);").findAll(file.readText())
            .associate { it.groupValues[1] to it.groupValues[2].trim().lowercase() }
    }

    private fun hex(color: Color): String = "#%06x".format(color.toArgb() and 0xFFFFFF)

    @Test
    fun paletteMatchesWebTokens() {
        val t = tokens()
        val mapping = mapOf(
            "bg" to CollectorPalette.Bg,
            "surface" to CollectorPalette.Surface,
            "surface-2" to CollectorPalette.Surface2,
            "border" to CollectorPalette.Border,
            "border-strong" to CollectorPalette.BorderStrong,
            "text" to CollectorPalette.Text,
            "text-muted" to CollectorPalette.TextMuted,
            "placeholder" to CollectorPalette.Placeholder,
            "disabled" to CollectorPalette.Disabled,
            "accent" to CollectorPalette.Accent,
            "accent-hover" to CollectorPalette.AccentHover,
            "accent-soft" to CollectorPalette.AccentSoft,
            "on-accent" to CollectorPalette.OnAccent,
            "success" to CollectorPalette.Success,
            "warning" to CollectorPalette.Warning,
            "danger" to CollectorPalette.Danger,
            "danger-hover" to CollectorPalette.DangerHover,
            "danger-bg" to CollectorPalette.DangerBg,
            "focus" to CollectorPalette.Focus,
        )
        for ((token, color) in mapping) {
            val expected = t[token] ?: error("missing token $token")
            assertEquals("token $token", expected, hex(color))
        }
    }

    @Test
    fun colorSchemeHasNoDefaultMaterialPalette() {
        val scheme = CollectorColorScheme
        assertEquals(CollectorPalette.SurfaceHighest, scheme.surfaceContainerHighest)
        assertEquals(CollectorPalette.Surface2, scheme.secondaryContainer)
        assertEquals(CollectorPalette.AccentSoft, scheme.primaryContainer)
        assertEquals(CollectorPalette.DangerBg, scheme.errorContainer)
        assertEquals(CollectorPalette.Surface, scheme.surfaceTint)
        assertEquals(CollectorPalette.BorderStrong, scheme.outline)
        assertEquals(CollectorPalette.Border, scheme.outlineVariant)
        assertEquals(CollectorPalette.TextMuted, scheme.tertiary)
        assertEquals(CollectorPalette.SurfaceLowest, scheme.surfaceContainerLowest)
        assertEquals(CollectorPalette.SurfaceHigh, scheme.surfaceContainerHigh)
    }
}
