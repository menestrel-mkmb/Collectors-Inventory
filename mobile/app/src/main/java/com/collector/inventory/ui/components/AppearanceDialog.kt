package com.collector.inventory.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.collector.inventory.ui.theme.LayoutClass
import com.collector.inventory.ui.theme.LocalLayoutClass
import com.collector.inventory.ui.theme.LocalThemeController
import com.collector.inventory.ui.theme.ThemeMode

@Composable
fun AppearanceDialog(onDismiss: () -> Unit) {
    val controller = LocalThemeController.current
    val configuration = LocalConfiguration.current
    val compactLayout = LocalLayoutClass.current == LayoutClass.CompactHeight ||
        configuration.screenWidthDp < 360 || configuration.fontScale >= 1.5f
    val closeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { withFrameNanos { }; closeFocus.requestFocus() } }

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().semantics { paneTitle = "Aparência" },
            ) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Aparência",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        "O tema padrão acompanha o sistema. A escolha fica salva neste aparelho.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .sizeIn(minHeight = 48.dp)
                                .selectable(
                                    selected = controller.mode == mode,
                                    role = Role.RadioButton,
                                    onClick = { controller.onModeChange(mode) },
                                )
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = controller.mode == mode, onClick = null)
                            Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    val closeModifier = if (compactLayout) Modifier.fillMaxWidth() else Modifier.align(Alignment.End)
                    SecondaryButton(
                        "Fechar",
                        onDismiss,
                        modifier = closeModifier.focusRequester(closeFocus),
                    )
                }
            }
        }
    }
}
