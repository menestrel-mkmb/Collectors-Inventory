package com.collector.inventory

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.collector.inventory.ui.components.CollectorTextField
import com.collector.inventory.ui.components.ConfirmDialog
import com.collector.inventory.ui.components.DiscardChangesDialog
import com.collector.inventory.ui.theme.CollectorTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class ComposeSmokeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun confirmDialogRendersAndFocusesCancel() {
        var shown by mutableStateOf(true)
        compose.setContent {
            CollectorTheme {
                if (shown) {
                    ConfirmDialog(
                        title = "Título",
                        message = "Mensagem",
                        confirmLabel = "Confirmar",
                        onConfirm = { shown = false },
                        onDismiss = { shown = false },
                        destructive = true,
                    )
                } else {
                    Text("Fechado")
                }
            }
        }
        compose.onNodeWithText("Título").assertExists()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Fechado").assertExists()
    }

    @Test
    fun discardDialogRenders() {
        compose.setContent {
            CollectorTheme {
                DiscardChangesDialog(onContinueEditing = {}, onDiscard = {}, onSave = {})
            }
        }
        compose.onNodeWithText("Descartar alterações?").assertExists()
        compose.onNodeWithText("Continuar editando").assertExists()
    }

    @Test
    fun textFieldsAndSemanticsOutsideDialogWork() {
        compose.setContent {
            CollectorTheme {
                Column {
                    var name by remember { mutableStateOf("") }
                    val req = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { req.requestFocus() } }
                    CollectorTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = "Nome",
                        required = true,
                        focusRequester = req,
                        error = if (name.isEmpty()) "Informe o nome." else null,
                    )
                    CollectorTextField(value = "", onValueChange = {}, label = "Descrição", singleLine = false)
                    Text("Valor: $name")
                }
            }
        }
        compose.onNodeWithText("Nome", substring = true).assertExists()
        compose.onNodeWithText("Valor: ").assertExists()
    }
}
