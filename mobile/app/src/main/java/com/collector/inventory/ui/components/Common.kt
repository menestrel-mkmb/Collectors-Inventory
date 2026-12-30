package com.collector.inventory.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.collector.inventory.domain.repo.ImageStore
import com.collector.inventory.ui.theme.LocalCollectorColors
import com.collector.inventory.ui.theme.LocalLayoutClass
import com.collector.inventory.ui.theme.LayoutClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun LocalImage(
    file: File?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val colors = LocalCollectorColors.current
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center,
    ) {
        if (file != null && file.isFile) {
            val request = remember(file.path, file.lastModified()) {
                ImageRequest.Builder(context)
                    .data(file)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = "Sem imagem",
                style = MaterialTheme.typography.labelSmall,
                color = colors.placeholder,
            )
        }
    }
}

@Composable
fun rememberImageFile(key: String?, imageStore: ImageStore, staging: Boolean = false): File? {
    val file by produceState<File?>(initialValue = null, key, staging) {
        value = if (key == null) null else withContext(Dispatchers.IO) {
            if (staging) imageStore.stagingFile(key) else imageStore.resolve(key)
        }
    }
    return file
}

@Composable
fun ScreenHeading(
    text: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
    )
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        modifier = modifier.sizeIn(minHeight = 48.dp),
    ) {
        Text(text)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        modifier = modifier.sizeIn(minHeight = 48.dp),
    ) { Text(text) }
}

@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.sizeIn(minHeight = 48.dp),
    ) { Text(text) }
}

@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
        ),
        modifier = modifier.sizeIn(minHeight = 48.dp),
    ) { Text(text) }
}

@Composable
fun ErrorBanner(message: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive },
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    modifier = Modifier.align(Alignment.End).sizeIn(minHeight = 48.dp),
                ) { Text(actionLabel) }
            }
        }
    }
}

@Composable
fun Badge(text: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = modifier,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun ErrorSummary(
    errors: List<Pair<String, String>>,
    onErrorClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (errors.isEmpty()) return
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive },
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Verifique os campos:", style = MaterialTheme.typography.titleSmall)
            errors.forEach { (key, message) ->
                Text(
                    text = "• $message",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClickLabel = "Ir para o campo") { onErrorClick(key) }
                        .padding(vertical = 6.dp)
                        .sizeIn(minHeight = 48.dp),
                )
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
    confirmEnabled: Boolean = true,
    extraContent: (@Composable () -> Unit)? = null,
    focusExtraOnOpen: Boolean = false,
) {
    val configuration = LocalConfiguration.current
    val compactLayout = LocalLayoutClass.current == LayoutClass.CompactHeight ||
        configuration.screenWidthDp < 360 || configuration.fontScale >= 1.5f
    val cancelFocus = remember { FocusRequester() }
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
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().semantics { paneTitle = title },
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.semantics { heading() })
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (extraContent != null) extraContent()
                if (!focusExtraOnOpen) {
                    LaunchedEffect(Unit) { runCatching { withFrameNanos { }; cancelFocus.requestFocus() } }
                }
                if (compactLayout) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (destructive) {
                            DangerButton(confirmLabel, onConfirm, Modifier.fillMaxWidth(), enabled = confirmEnabled)
                        } else {
                            PrimaryButton(confirmLabel, onConfirm, Modifier.fillMaxWidth(), enabled = confirmEnabled)
                        }
                        SecondaryButton("Cancelar", onDismiss, Modifier.fillMaxWidth().focusRequester(cancelFocus))
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        SecondaryButton("Cancelar", onDismiss, Modifier.focusRequester(cancelFocus))
                        if (destructive) {
                            DangerButton(confirmLabel, onConfirm, enabled = confirmEnabled)
                        } else {
                            PrimaryButton(confirmLabel, onConfirm, enabled = confirmEnabled)
                        }
                    }
                }
            }
        }
    }

    }
}

@Composable
fun DiscardChangesDialog(
    onContinueEditing: () -> Unit,
    onDiscard: () -> Unit,
    onSave: (() -> Unit)? = null,
) {
    val configuration = LocalConfiguration.current
    val compactLayout = LocalLayoutClass.current == LayoutClass.CompactHeight ||
        configuration.screenWidthDp < 360 || configuration.fontScale >= 1.5f || onSave != null
    val continueFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { withFrameNanos { }; continueFocus.requestFocus() } }
    Dialog(onDismissRequest = onContinueEditing) {
        Box(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().semantics { paneTitle = "Descartar alterações?" },
            ) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Descartar alterações?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                    Text("As alterações não salvas serão perdidas.", style = MaterialTheme.typography.bodyMedium)
                    if (compactLayout) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (onSave != null) PrimaryButton("Salvar", onSave, Modifier.fillMaxWidth())
                            SecondaryButton("Continuar editando", onContinueEditing, Modifier.fillMaxWidth().focusRequester(continueFocus))
                            DangerButton("Descartar", onDiscard, Modifier.fillMaxWidth())
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        ) {
                            DangerButton("Descartar", onDiscard)
                            SecondaryButton("Continuar editando", onContinueEditing, Modifier.focusRequester(continueFocus))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SkeletonBox(modifier: Modifier = Modifier, height: Dp = 72.dp) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .sizeIn(minHeight = height)
            .background(LocalCollectorColors.current.skeleton, MaterialTheme.shapes.medium),
    )
}
