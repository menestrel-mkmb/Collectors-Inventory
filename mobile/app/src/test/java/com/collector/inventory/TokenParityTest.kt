package com.collector.inventory

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.collector.inventory.ui.theme.CollectorDarkColorScheme
import com.collector.inventory.ui.theme.CollectorLightColorScheme
import com.collector.inventory.ui.theme.DarkCollectorColors
import com.collector.inventory.ui.theme.LightCollectorColors
import com.collector.inventory.ui.theme.Nord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow

class TokenParityTest {
    private data class CssTokens(
        val primitives: Map<String, String>,
        val light: Map<String, String>,
        val dark: Map<String, String>,
        val components: Map<String, String>,
    )

    private val css: CssTokens by lazy { parseTokens() }

    private fun tokensFile(): File = listOf(
        File("../../frontend/src/styles/tokens.css"),
        File("../frontend/src/styles/tokens.css"),
    ).firstOrNull { it.exists() } ?: error("tokens.css not found")

    private fun parseTokens(): CssTokens {
        val text = tokensFile().readText()
            .replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
            .substringBefore("@media")
        val primitives = mutableMapOf<String, String>()
        val light = mutableMapOf<String, String>()
        val dark = mutableMapOf<String, String>()
        val components = mutableMapOf<String, String>()
        val block = Regex("([^{}]+)\\{([^{}]*)\\}")
        val decl = Regex("(--[a-z0-9-]+):\\s*([^;]+);")
        for (match in block.findAll(text)) {
            val selector = match.groupValues[1].trim()
            val values = decl.findAll(match.groupValues[2]).associate { it.groupValues[1] to it.groupValues[2].trim() }
            when {
                selector.contains("[data-theme='dark']") && selector.contains("[data-theme='light']") ->
                    components.putAll(values)
                selector.contains("[data-theme='dark']") -> dark.putAll(values)
                selector.contains("[data-theme='light']") -> light.putAll(values)
                selector == ":root" -> primitives.putAll(values)
            }
        }
        return CssTokens(primitives, light, dark, components)
    }

    private fun resolve(theme: Map<String, String>, name: String): String {
        val map = css.primitives + css.components + theme
        var value = map["--$name"] ?: error("missing token --$name")
        var depth = 0
        while (true) {
            val match = Regex("^var\\((--[a-z0-9-]+)\\)$").matchEntire(value) ?: return value
            value = map[match.groupValues[1]] ?: error("missing token ${match.groupValues[1]}")
            if (++depth > 20) error("var cycle at --$name")
        }
    }

    private fun hex(color: Color): String = "#%06x".format(color.toArgb() and 0xFFFFFF)

    private fun hexFromCss(theme: Map<String, String>, token: String): String = resolve(theme, token).lowercase()

    private fun assertScheme(scheme: ColorScheme, theme: Map<String, String>, extra: Map<String, String>, extraName: String) {
        val common = mapOf(
            "primary" to "color-primary",
            "onPrimary" to "color-on-primary",
            "primaryContainer" to "color-info-subtle",
            "secondary" to "color-secondary",
            "onSecondary" to "color-on-secondary",
            "secondaryContainer" to "color-surface-alt",
            "onSecondaryContainer" to "color-on-background",
            "tertiary" to "color-info",
            "onTertiary" to "color-on-info",
            "tertiaryContainer" to "color-info-subtle",
            "background" to "color-background",
            "onBackground" to "color-on-background",
            "surface" to "color-surface",
            "onSurface" to "color-on-surface",
            "surfaceVariant" to "color-surface-alt",
            "onSurfaceVariant" to "color-on-surface-muted",
            "surfaceTint" to "color-surface",
            "inverseSurface" to "color-on-background",
            "inverseOnSurface" to "color-background",
            "error" to "color-danger",
            "onError" to "color-on-danger",
            "errorContainer" to "color-danger-subtle",
            "onErrorContainer" to "color-danger",
            "outline" to "color-border",
            "outlineVariant" to "color-border-subtle",
            "scrim" to "color-backdrop",
        ) + extra
        val actual = mapOf(
            "primary" to scheme.primary,
            "onPrimary" to scheme.onPrimary,
            "primaryContainer" to scheme.primaryContainer,
            "onPrimaryContainer" to scheme.onPrimaryContainer,
            "secondary" to scheme.secondary,
            "onSecondary" to scheme.onSecondary,
            "secondaryContainer" to scheme.secondaryContainer,
            "onSecondaryContainer" to scheme.onSecondaryContainer,
            "tertiary" to scheme.tertiary,
            "onTertiary" to scheme.onTertiary,
            "tertiaryContainer" to scheme.tertiaryContainer,
            "onTertiaryContainer" to scheme.onTertiaryContainer,
            "background" to scheme.background,
            "onBackground" to scheme.onBackground,
            "surface" to scheme.surface,
            "onSurface" to scheme.onSurface,
            "surfaceVariant" to scheme.surfaceVariant,
            "onSurfaceVariant" to scheme.onSurfaceVariant,
            "surfaceTint" to scheme.surfaceTint,
            "inverseSurface" to scheme.inverseSurface,
            "inverseOnSurface" to scheme.inverseOnSurface,
            "error" to scheme.error,
            "onError" to scheme.onError,
            "errorContainer" to scheme.errorContainer,
            "onErrorContainer" to scheme.onErrorContainer,
            "outline" to scheme.outline,
            "outlineVariant" to scheme.outlineVariant,
            "scrim" to scheme.scrim,
        )
        for ((role, token) in common) {
            assertEquals("$extraName $role", hexFromCss(theme, token), hex(actual.getValue(role)))
        }
        for ((role, token) in extra) {
            if (role in actual) assertEquals("$extraName $role", hexFromCss(theme, token), hex(actual.getValue(role)))
        }
    }

    @Test
    fun nordPrimitivesMatchWebTokens() {
        val expected = mapOf(
            "nord0" to Nord.nord0, "nord1" to Nord.nord1, "nord2" to Nord.nord2, "nord3" to Nord.nord3,
            "nord4" to Nord.nord4, "nord5" to Nord.nord5, "nord6" to Nord.nord6, "nord7" to Nord.nord7,
            "nord8" to Nord.nord8, "nord9" to Nord.nord9, "nord10" to Nord.nord10, "nord11" to Nord.nord11,
            "nord12" to Nord.nord12, "nord13" to Nord.nord13, "nord14" to Nord.nord14, "nord15" to Nord.nord15,
        )
        for ((token, color) in expected) {
            assertEquals("token --$token", css.primitives["--$token"], hex(color))
        }
    }

    @Test
    fun lightSchemeMatchesWebTokens() {
        assertScheme(
            CollectorLightColorScheme,
            css.light,
            mapOf("onPrimaryContainer" to "color-primary-active", "onTertiaryContainer" to "color-primary-active"),
            "light",
        )
        val c = LightCollectorColors
        assertEquals(hexFromCss(css.light, "color-success"), hex(c.success))
        assertEquals(hexFromCss(css.light, "color-warning"), hex(c.warning))
        assertEquals(hexFromCss(css.light, "color-disabled-text"), hex(c.disabled))
        assertEquals(hexFromCss(css.light, "color-on-surface-muted"), hex(c.placeholder))
        assertEquals(hexFromCss(css.light, "focus-ring-color"), hex(c.focus))
        assertEquals(hexFromCss(css.light, "color-surface-alt"), hex(c.skeleton))
    }

    @Test
    fun darkSchemeMatchesWebTokens() {
        assertScheme(
            CollectorDarkColorScheme,
            css.dark,
            mapOf("onPrimaryContainer" to "color-primary", "onTertiaryContainer" to "color-primary"),
            "dark",
        )
        val c = DarkCollectorColors
        assertEquals(hexFromCss(css.dark, "color-success"), hex(c.success))
        assertEquals(hexFromCss(css.dark, "color-warning"), hex(c.warning))
        assertEquals(hexFromCss(css.dark, "color-disabled-text"), hex(c.disabled))
        assertEquals(hexFromCss(css.dark, "color-on-surface-muted"), hex(c.placeholder))
        assertEquals(hexFromCss(css.dark, "focus-ring-color"), hex(c.focus))
        assertEquals(hexFromCss(css.dark, "color-surface-alt"), hex(c.skeleton))
    }

    @Test
    fun schemesDoNotUseDefaultMaterialPalette() {
        val checks: List<Pair<(ColorScheme) -> Color, String>> = listOf(
            { s: ColorScheme -> s.primary } to "primary", { s: ColorScheme -> s.onPrimary } to "onPrimary",
            { s: ColorScheme -> s.primaryContainer } to "primaryContainer", { s: ColorScheme -> s.onPrimaryContainer } to "onPrimaryContainer",
            { s: ColorScheme -> s.secondary } to "secondary", { s: ColorScheme -> s.onSecondary } to "onSecondary",
            { s: ColorScheme -> s.secondaryContainer } to "secondaryContainer", { s: ColorScheme -> s.onSecondaryContainer } to "onSecondaryContainer",
            { s: ColorScheme -> s.tertiary } to "tertiary", { s: ColorScheme -> s.onTertiary } to "onTertiary",
            { s: ColorScheme -> s.tertiaryContainer } to "tertiaryContainer", { s: ColorScheme -> s.onTertiaryContainer } to "onTertiaryContainer",
            { s: ColorScheme -> s.background } to "background", { s: ColorScheme -> s.onBackground } to "onBackground",
            { s: ColorScheme -> s.surface } to "surface", { s: ColorScheme -> s.onSurface } to "onSurface",
            { s: ColorScheme -> s.surfaceVariant } to "surfaceVariant", { s: ColorScheme -> s.onSurfaceVariant } to "onSurfaceVariant",
            { s: ColorScheme -> s.surfaceTint } to "surfaceTint", { s: ColorScheme -> s.inverseSurface } to "inverseSurface",
            { s: ColorScheme -> s.inverseOnSurface } to "inverseOnSurface", { s: ColorScheme -> s.error } to "error",
            { s: ColorScheme -> s.onError } to "onError", { s: ColorScheme -> s.errorContainer } to "errorContainer",
            { s: ColorScheme -> s.onErrorContainer } to "onErrorContainer", { s: ColorScheme -> s.outline } to "outline",
            { s: ColorScheme -> s.outlineVariant } to "outlineVariant", { s: ColorScheme -> s.surfaceBright } to "surfaceBright",
            { s: ColorScheme -> s.surfaceDim } to "surfaceDim", { s: ColorScheme -> s.surfaceContainer } to "surfaceContainer",
            { s: ColorScheme -> s.surfaceContainerHigh } to "surfaceContainerHigh",
            { s: ColorScheme -> s.surfaceContainerHighest } to "surfaceContainerHighest",
            { s: ColorScheme -> s.surfaceContainerLow } to "surfaceContainerLow",
            { s: ColorScheme -> s.primaryFixed } to "primaryFixed", { s: ColorScheme -> s.primaryFixedDim } to "primaryFixedDim",
            { s: ColorScheme -> s.onPrimaryFixed } to "onPrimaryFixed", { s: ColorScheme -> s.onPrimaryFixedVariant } to "onPrimaryFixedVariant",
            { s: ColorScheme -> s.secondaryFixed } to "secondaryFixed", { s: ColorScheme -> s.secondaryFixedDim } to "secondaryFixedDim",
            { s: ColorScheme -> s.onSecondaryFixed } to "onSecondaryFixed", { s: ColorScheme -> s.onSecondaryFixedVariant } to "onSecondaryFixedVariant",
            { s: ColorScheme -> s.tertiaryFixed } to "tertiaryFixed", { s: ColorScheme -> s.tertiaryFixedDim } to "tertiaryFixedDim",
            { s: ColorScheme -> s.onTertiaryFixed } to "onTertiaryFixed", { s: ColorScheme -> s.onTertiaryFixedVariant } to "onTertiaryFixedVariant",
        )
        val lightDefault = lightColorScheme()
        val darkDefault = darkColorScheme()
        for ((getter, name) in checks) {
            assertNotEquals("light $name uses default M3", getter(lightDefault), getter(CollectorLightColorScheme))
            assertNotEquals("dark $name uses default M3", getter(darkDefault), getter(CollectorDarkColorScheme))
        }
    }

    private fun luminance(color: Color): Double {
        val argb = color.toArgb()
        val channels = listOf((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF)
            .map { it / 255.0 }
            .map { s -> if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2]
    }

    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(luminance(a), luminance(b)).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun assertContrast(pairs: List<Triple<String, Color, Color>>) {
        val failures = pairs.mapNotNull { (name, fg, bg) ->
            val ratio = contrast(fg, bg)
            if (ratio + 1e-9 < 3.0) "$name=%.2f".format(ratio) else null
        }
        assertTrue("pairs below 3:1: $failures", failures.isEmpty())
    }

    @Test
    fun contrastContractHoldsForBothThemes() {
        for ((name, scheme) in listOf(
            "light" to CollectorLightColorScheme,
            "dark" to CollectorDarkColorScheme,
        )) {
            val textPairs = listOf(
                Triple("$name onBackground/background", scheme.onBackground, scheme.background),
                Triple("$name onSurface/surface", scheme.onSurface, scheme.surface),
                Triple("$name onSurface/surfaceVariant", scheme.onSurface, scheme.surfaceVariant),
                Triple("$name onSurfaceVariant/surfaceVariant", scheme.onSurfaceVariant, scheme.surfaceVariant),
                Triple("$name onSurfaceVariant/surface", scheme.onSurfaceVariant, scheme.surface),
                Triple("$name onPrimary/primary", scheme.onPrimary, scheme.primary),
                Triple("$name onSecondary/secondary", scheme.onSecondary, scheme.secondary),
                Triple("$name onError/error", scheme.onError, scheme.error),
                Triple("$name onErrorContainer/errorContainer", scheme.onErrorContainer, scheme.errorContainer),
                Triple("$name onPrimaryContainer/primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer),
                Triple("$name onTertiaryContainer/tertiaryContainer", scheme.onTertiaryContainer, scheme.tertiaryContainer),
                Triple("$name onTertiary/tertiary", scheme.onTertiary, scheme.tertiary),
            ).mapNotNull { if (contrast(it.second, it.third) >= 4.5) null else it.copy(first = "${it.first}=%.2f".format(contrast(it.second, it.third))) }
            assertTrue("text pairs below 4.5:1: ${textPairs.map { it.first }}", textPairs.isEmpty())

            val colors = if (name == "light") LightCollectorColors else DarkCollectorColors
            assertContrast(
                listOf(
                    Triple("$name outline/background", scheme.outline, scheme.background),
                    Triple("$name outline/surface", scheme.outline, scheme.surface),
                    Triple("$name outline/surfaceVariant", scheme.outline, scheme.surfaceVariant),
                    Triple("$name focus/background", colors.focus, scheme.background),
                    Triple("$name focus/surface", colors.focus, scheme.surface),
                    Triple("$name focus/surfaceVariant", colors.focus, scheme.surfaceVariant),
                )
            )
            val statusPairs = listOf(
                Triple("$name success/background", colors.success, scheme.background),
                Triple("$name success/surface", colors.success, scheme.surface),
                Triple("$name warning/background", colors.warning, scheme.background),
                Triple("$name warning/surface", colors.warning, scheme.surface),
            )
            val badStatus = statusPairs.filter { contrast(it.second, it.third) < 4.5 }
            assertTrue("status pairs below 4.5:1: ${badStatus.map { it.first }}", badStatus.isEmpty())
        }
    }
}
