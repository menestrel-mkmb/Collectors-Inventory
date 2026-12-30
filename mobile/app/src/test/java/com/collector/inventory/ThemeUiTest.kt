package com.collector.inventory

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.collector.inventory.ui.components.AppearanceDialog
import com.collector.inventory.ui.navigation.AppNavHost
import com.collector.inventory.ui.theme.CollectorTheme
import com.collector.inventory.ui.theme.LocalThemeController
import com.collector.inventory.ui.theme.ThemeController
import com.collector.inventory.ui.theme.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class ThemeUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun appearanceDialogOffersThreeModesAndAppliesSelection() {
        val modeState = mutableStateOf(ThemeMode.System)
        val selections = mutableListOf<ThemeMode>()
        compose.setContent {
            val current = modeState.value
            CollectorTheme(mode = current) {
                CompositionLocalProvider(
                    LocalThemeController provides ThemeController(current) { mode ->
                        selections += mode
                        modeState.value = mode
                    },
                ) {
                    AppearanceDialog(onDismiss = {})
                }
            }
        }
        compose.onNodeWithText("Aparência").assertExists()
        compose.onNodeWithText("Sistema").assertExists()
        compose.onNodeWithText("Escuro").performClick()
        compose.runOnIdle {
            assertEquals(listOf(ThemeMode.Dark), selections)
            assertEquals(ThemeMode.Dark, modeState.value)
        }
        compose.onNodeWithText("Claro").performClick()
        compose.onNodeWithText("Sistema").performClick()
        compose.runOnIdle {
            assertEquals(listOf(ThemeMode.Dark, ThemeMode.Light, ThemeMode.System), selections)
        }
    }

    @Test
    fun themeModeIsPersistedInPreferences() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val container = AppContainer(context, useBundledDriver = false, inMemory = true)
        assertEquals(ThemeMode.System, container.themeMode())
        container.setThemeMode(ThemeMode.Dark)
        assertEquals(ThemeMode.Dark, container.themeMode())
        container.setThemeMode(ThemeMode.Light)
        assertEquals(ThemeMode.Light, container.themeMode())
        container.setThemeMode(ThemeMode.System)
        assertEquals(ThemeMode.System, container.themeMode())
    }

    @Test
    fun catalogMenuOpensAppearanceDialog() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val container = AppContainer(context, useBundledDriver = false, inMemory = true)
        runBlocking { container.collectionTypeService.createType("HQ", "Heróis") }
        compose.setContent {
            CollectorTheme {
                AppNavHost(container)
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Nenhum item ainda").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("HQ").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Gerenciar tipos…").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Aparência…").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Aparência").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Escuro").assertExists()
    }
}
