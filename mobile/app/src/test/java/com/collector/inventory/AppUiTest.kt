package com.collector.inventory

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.collector.inventory.ui.navigation.AppNavHost
import com.collector.inventory.ui.theme.CollectorTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class AppUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun catalogEmptyItemFormValidationDiscardAndEditor() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val container = AppContainer(context, useBundledDriver = false, inMemory = true)
        val typeId = runBlocking {
            container.collectionTypeService.createType("HQ", "Heróis").type.id
        }
        compose.setContent {
            CollectorTheme {
                AppNavHost(container)
            }
        }
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Nenhum item ainda").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Cadastrar primeiro item").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Imagens (", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        // Name is the first editable field in the form.
        compose.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextInput("HQ #1")
        compose.onNodeWithText("Salvar item").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Verifique os campos:").fetchSemanticsNodes().isNotEmpty()
        }
        // Cancel with dirty form opens discard dialog; discard returns to catalog.
        compose.onNodeWithText("Cancelar").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Descartar alterações?").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Descartar").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Nenhum item ainda").fetchSemanticsNodes().isNotEmpty()
        }
        // Go to types and open the editor.
        compose.onNodeWithText("HQ ▾").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Gerenciar tipos…").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Gerenciar tipos…").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Tipos de coleção").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("HQ").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Estado de Conservação").fetchSemanticsNodes().isNotEmpty()
        }
        // Add an inline custom field.
        compose.onNodeWithText("Adicionar campo").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Novo campo").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performTextInput("Ano")
        compose.onNodeWithText("Salvar campo").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Novo campo").fetchSemanticsNodes().isEmpty()
        }
        // Verify persisted in DB for the seeded type.
        val fields = runBlocking { container.collectionTypeService.listFields(typeId) }
        assertTrue("fields=" + fields.joinToString { it.name }, fields.any { it.name == "Ano" })
    }
}
