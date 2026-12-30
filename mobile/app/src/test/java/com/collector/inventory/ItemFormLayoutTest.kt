package com.collector.inventory

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.collector.inventory.ui.navigation.AppNavHost
import com.collector.inventory.ui.theme.CollectorTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class ItemFormLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun quantityFieldAndStepperButtonsShareTheSameBaseline() {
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
        compose.onNodeWithText("Cadastrar primeiro item").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasSetTextAction() and hasText("1")).fetchSemanticsNodes().isNotEmpty()
        }

        val nameField = compose.onAllNodes(hasSetTextAction())[0].fetchSemanticsNode().boundsInRoot
        val quantityField = compose.onNode(hasSetTextAction() and hasText("1")).fetchSemanticsNode().boundsInRoot
        val minus = compose.onNodeWithContentDescription("Diminuir quantidade").fetchSemanticsNode().boundsInRoot
        val plus = compose.onNodeWithContentDescription("Aumentar quantidade").fetchSemanticsNode().boundsInRoot

        assertEquals("quantity field must start at the same x as other fields", nameField.left, quantityField.left, 1f)
        assertEquals("minus and plus must have the same size", minus.height, plus.height, 1f)
        assertEquals("minus and plus must align", minus.top, plus.top, 1f)
        assertTrue("stepper buttons must live inside the field", plus.right <= quantityField.right + 1f)
        assertTrue("quantity field should be visible", quantityField.height > 0f)
        // M3 centers trailing icons on the text line (slightly below the outline's geometric center).
        assertTrue(
            "stepper must sit on the field's text line (stepper=${plus.center.y} field=${quantityField.center.y})",
            abs(plus.center.y - quantityField.center.y) <= 16f,
        )

        val plusGlyph = compose.onNodeWithText("+", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val plusCenterY = plus.center.y
        val glyphCenterY = plusGlyph.center.y
        assertTrue(
            "plus glyph must be vertically centered in its button (glyph=$glyphCenterY button=$plusCenterY)",
            abs(glyphCenterY - plusCenterY) <= 2f,
        )
    }
}
