package com.collector.inventory.ui.types

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.collector.inventory.AppContainer
import com.collector.inventory.R
import com.collector.inventory.ui.components.AppearanceDialog
import com.collector.inventory.ui.components.ConfirmDialog
import com.collector.inventory.ui.components.CollectorTextField
import com.collector.inventory.ui.components.ErrorBanner
import com.collector.inventory.ui.components.PrimaryButton
import com.collector.inventory.ui.components.ScreenHeading
import com.collector.inventory.ui.components.SecondaryButton
import com.collector.inventory.ui.components.SkeletonBox
import com.collector.inventory.ui.navigation.TypeEditorRoute

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TypesScreen(container: AppContainer, navController: NavHostController) {
    val vm: TypesViewModel = viewModel(factory = TypesViewModel.Factory(container))
    val state by vm.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var actionsOpen by remember { mutableStateOf(false) }
    var appearanceOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.createdTypeId) {
        val id = state.createdTypeId
        if (id != null) {
            vm.consumeCreated()
            navController.navigate(TypeEditorRoute(id))
        }
    }
    LaunchedEffect(state.snackbar) {
        state.snackbar?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearSnackbar()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Tipos de coleção",
                        modifier = Modifier.semantics { heading() },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (navController.previousBackStackEntry != null) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Voltar")
                        }
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { actionsOpen = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Mais ações")
                        }
                        DropdownMenu(expanded = actionsOpen, onDismissRequest = { actionsOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Aparência…") },
                                onClick = {
                                    actionsOpen = false
                                    appearanceOpen = true
                                },
                                modifier = Modifier.sizeIn(minHeight = 48.dp),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading && state.types.isEmpty() -> Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Carregando tipos…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SkeletonBox(height = 96.dp)
                    SkeletonBox(height = 96.dp)
                    SkeletonBox(height = 96.dp)
                }
                state.error != null && state.types.isEmpty() -> Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ErrorBanner(state.error ?: "Erro", actionLabel = "Tentar novamente", onAction = { vm.retry() })
                }
                state.types.isEmpty() -> Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ScreenHeading("Nenhum tipo de coleção")
                    Text(
                        "Crie um tipo para definir campos e views de imagem dos seus itens.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PrimaryButton("Criar tipo de coleção", onClick = { vm.openCreate() }, modifier = Modifier.fillMaxWidth())
                }
                else -> Column(Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        PrimaryButton("Novo tipo", onClick = { vm.openCreate() })
                    }
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxHeight().widthIn(max = 1000.dp).fillMaxWidth(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(state.types, key = { it.type.id }) { summary ->
                                TypeCard(
                                    summary = summary,
                                    onOpen = {
                                        container.setLastTypeId(summary.type.id)
                                        navController.navigate(TypeEditorRoute(summary.type.id))
                                    },
                                    onDelete = { vm.requestDelete(summary) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (state.createOpen) {
        val nameFocus = remember { FocusRequester() }
        var name by remember { mutableStateOf("") }
        var description by remember { mutableStateOf("") }
        LaunchedEffect(Unit) { runCatching { androidx.compose.runtime.withFrameNanos { }; nameFocus.requestFocus() } }
        ConfirmDialog(
            title = "Novo tipo de coleção",
            message = "Nome e descrição do tipo. Os campos Nome, Estado de Conservação e a view Principal serão criados automaticamente.",
            confirmLabel = if (state.createSaving) "Salvando…" else "Criar tipo",
            onConfirm = { vm.createType(name, description) },
            onDismiss = { vm.closeCreate() },
            destructive = false,
            confirmEnabled = !state.createSaving,
            focusExtraOnOpen = true,
            extraContent = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CollectorTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = "Nome",
                        required = true,
                        error = state.createError,
                        enabled = !state.createSaving,
                        focusRequester = nameFocus,
                    )
                    CollectorTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = "Descrição",
                        singleLine = false,
                        enabled = !state.createSaving,
                    )
                }
            },
        )
    }

    state.deleteTarget?.let { target ->
        if (state.deleteError != null) {
            ConfirmDialog(
                title = "Não foi possível excluir",
                message = state.deleteError ?: "",
                confirmLabel = "Abrir Ajustes",
                onConfirm = {
                    vm.dismissDelete()
                    navController.navigate(TypeEditorRoute(target.type.id))
                },
                onDismiss = { vm.dismissDelete() },
                destructive = false,
            )
        } else if (target.itemCount > 0) {
            ConfirmDialog(
                title = "Tipo com itens",
                message = "\"${target.type.name}\" possui ${target.itemCount} item(ns). A exclusão forçada fica em Ajustes → Zona de risco e apaga itens, valores e imagens.",
                confirmLabel = "Abrir Ajustes",
                onConfirm = {
                    vm.dismissDelete()
                    navController.navigate(TypeEditorRoute(target.type.id))
                },
                onDismiss = { vm.dismissDelete() },
                destructive = false,
            )
        } else {
            ConfirmDialog(
                title = "Excluir tipo de coleção",
                message = "Excluir \"${target.type.name}\" remove o tipo, seus campos e views. Não há itens neste tipo.",
                confirmLabel = if (state.deleteSaving) "Excluindo…" else "Excluir",
                onConfirm = { vm.confirmDelete() },
                onDismiss = { vm.dismissDelete() },
                confirmEnabled = !state.deleteSaving,
            )
        }
    }

    if (appearanceOpen) {
        AppearanceDialog(onDismiss = { appearanceOpen = false })
    }
}

@Composable
private fun TypeCard(
    summary: com.collector.inventory.domain.model.CollectionTypeSummary,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClickLabel = "Abrir editor de ${summary.type.name}", onClick = onOpen)
                    .padding(vertical = 4.dp)
                    .sizeIn(minHeight = 48.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(summary.type.name, style = MaterialTheme.typography.titleMedium)
                summary.type.description?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val pluralQty = summary.itemCount.coerceAtMost(Int.MAX_VALUE)
                Text(
                    pluralStringResource(R.plurals.items_count, pluralQty, summary.itemCount) + " · " +
                        pluralStringResource(R.plurals.pieces_count, pluralQty, summary.totalQuantity),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "${summary.fieldCount} campos · ${summary.imageViewCount} views",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Mais ações de ${summary.type.name}")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Excluir") },
                        onClick = { menuOpen = false; onDelete() },
                        modifier = Modifier.sizeIn(minHeight = 48.dp),
                    )
                }
            }
        }
    }
}
