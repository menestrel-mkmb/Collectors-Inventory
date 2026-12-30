package com.collector.inventory.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.semantics
import com.collector.inventory.R
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import com.collector.inventory.AppContainer
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.ImageView
import com.collector.inventory.ui.components.Badge
import com.collector.inventory.ui.components.CollectorTextField
import com.collector.inventory.ui.components.ConfirmDialog
import com.collector.inventory.ui.components.DangerButton
import com.collector.inventory.ui.components.DiscardChangesDialog
import com.collector.inventory.ui.components.ErrorBanner
import com.collector.inventory.ui.components.ErrorSummary
import com.collector.inventory.ui.components.GhostButton
import com.collector.inventory.ui.components.PrimaryButton
import com.collector.inventory.ui.components.SecondaryButton
import com.collector.inventory.ui.navigation.CatalogRoute
import com.collector.inventory.ui.navigation.TypesRoute
import com.collector.inventory.ui.theme.LocalLayoutClass
import com.collector.inventory.ui.theme.LayoutClass

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TypeEditorScreen(
    container: AppContainer,
    typeId: Int,
    navController: NavHostController,
    savedStateHandle: SavedStateHandle,
) {
    val vm: TypeEditorViewModel = viewModel(
        key = "editor-$typeId",
        factory = TypeEditorViewModel.Factory(container, savedStateHandle, typeId),
    )
    val state by vm.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var pendingAfterDiscard by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun guarded(action: () -> Unit) {
        if (state.dirtyKeys.isNotEmpty()) {
            pendingAfterDiscard = action
            showDiscardDialog = true
        } else {
            action()
        }
    }
    val detail = state.detail

    LaunchedEffect(state.snackbar) {
        state.snackbar?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearSnackbar()
        }
    }
    LaunchedEffect(state.deletedType) {
        if (state.deletedType) {
            navController.navigate(TypesRoute) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    BackHandler(enabled = state.dirtyKeys.isNotEmpty()) {
        pendingAfterDiscard = { navController.popBackStack() }
        showDiscardDialog = true
    }
    if (showDiscardDialog) {
        DiscardChangesDialog(
            onContinueEditing = { showDiscardDialog = false; pendingAfterDiscard = null },
            onDiscard = {
                showDiscardDialog = false
                vm.clearDirty()
                val action = pendingAfterDiscard
                pendingAfterDiscard = null
                action?.invoke()
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        detail?.type?.name ?: "Tipo de coleção",
                        modifier = Modifier.semantics { heading() },
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = { guarded { navController.popBackStack() } }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Voltar")
                    }
                },
                actions = {
                    TextButton(onClick = {
                        guarded {
                            container.setLastTypeId(typeId)
                            val previous = navController.previousBackStackEntry?.destination
                            if (previous?.hasRoute<CatalogRoute>() == true) {
                                navController.popBackStack()
                            } else {
                                navController.navigate(CatalogRoute(typeId)) {
                                    popUpTo<TypesRoute> { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        }
                    }) { Text("Ver itens") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading && detail == null -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Carregando…",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                state.loadError != null && detail == null -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ErrorBanner(state.loadError ?: "", actionLabel = "Tentar novamente", onAction = { vm.retry() })
                }
                detail == null -> Unit
                else -> {
                    PrimaryScrollableTabRow(
                        selectedTabIndex = state.tab,
                        edgePadding = 0.dp,
                        containerColor = MaterialTheme.colorScheme.background,
                    ) {
                        listOf("Campos", "Imagens", "Ajustes").forEachIndexed { index, title ->
                            Tab(
                                selected = state.tab == index,
                                onClick = { guarded { vm.selectTab(index) } },
                                text = { Text(title, maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                    when (state.tab) {
                        0 -> FieldsTab(detail.fields, detail.itemCount, state, vm, onToggleField = { key -> guarded { vm.toggleFieldForm(key) } })
                        1 -> ViewsTab(detail.views, detail.itemCount, state, vm)
                        else -> SettingsTab(detail.type.name, detail.type.description, detail.itemCount, state, vm)
                    }
                }
            }
        }
    }

    state.deleteFieldTarget?.let { field ->
        ConfirmDialog(
            title = "Excluir campo",
            message = "Excluir \"${field.name}\" remove o valor deste campo de ${field.usageCount} item(ns) e não pode ser desfeito.",
            confirmLabel = "Excluir campo",
            onConfirm = { vm.confirmDeleteField() },
            onDismiss = { vm.dismissDeleteField() },
        )
    }
    state.deleteViewTarget?.let { view ->
        ConfirmDialog(
            title = "Excluir view",
            message = "Excluir a view \"${view.name}\"? Ela não possui imagens vinculadas.",
            confirmLabel = "Excluir view",
            onConfirm = { vm.confirmDeleteView() },
            onDismiss = { vm.dismissDeleteView() },
        )
    }
    state.confirmAddViewName?.let { name ->
        ConfirmDialog(
            title = "Adicionar view",
            message = "Os ${detail?.itemCount ?: 0} itens existentes ficarão com imagem pendente nesta view até serem editados.",
            confirmLabel = "Adicionar view",
            onConfirm = { vm.confirmAddView() },
            onDismiss = { vm.dismissConfirmAddView() },
            destructive = false,
        )
    }
    if (state.deleteTypeConfirm) {
        ConfirmDialog(
            title = "Excluir tipo de coleção",
            message = "Excluir \"${detail?.type?.name ?: ""}\" remove o tipo, seus campos e views. Não há itens neste tipo.",
            confirmLabel = if (state.deletingType) "Excluindo…" else "Excluir tipo",
            onConfirm = { vm.deleteType(force = false) },
            onDismiss = { vm.dismissSimpleDeleteType() },
            confirmEnabled = !state.deletingType,
            extraContent = state.deleteTypeError?.let { err -> { ErrorBanner(err) } },
            focusExtraOnOpen = state.deleteTypeError != null,
        )
    }
    if (state.forcedDeleteOpen) {
        ForcedDeleteDialog(
            typeName = detail?.type?.name ?: "",
            itemCount = detail?.itemCount ?: 0,
            deleting = state.deletingType,
            error = state.deleteTypeError,
            onConfirm = { vm.deleteType(force = true) },
            onDismiss = { vm.dismissForcedDelete() },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldsTab(
    fields: List<FieldDefinition>,
    itemCount: Int,
    state: TypeEditorUiState,
    vm: TypeEditorViewModel,
    onToggleField: (Int?) -> Unit,
) {
    val scrollState = rememberScrollState()
    val editFocus = remember { mutableStateMapOf<Int, FocusRequester>() }
    var pendingEditFocus by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(fields, pendingEditFocus) {
        val id = pendingEditFocus ?: return@LaunchedEffect
        editFocus[id]?.let { req -> runCatching { req.requestFocus() } }
        pendingEditFocus = null
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(scrollState).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SecondaryButton(
                text = "Adicionar campo",
                onClick = { onToggleField(-1) },
                enabled = fields.size < 50 && state.expandedFieldKey != -1,
            )
            Text(
                "${fields.size}/50 campos · " + pluralStringResource(R.plurals.items_count, itemCount, itemCount),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.expandedFieldKey == -1) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Novo campo", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                    FieldEditorForm(
                        existing = null,
                        allTags = state.allTags,
                        errors = state.fieldErrors,
                        generalError = state.fieldGeneralError,
                        saving = state.savingField,
                        onSave = { create, update -> vm.saveField(null, create, update) },
                        onCancel = { vm.closeFieldForm() },
                        onDirtyChange = { vm.setDirty("field", it) },
                    )
                }
            }
        }
        fields.forEachIndexed { index, field ->
            val editRequester = remember(field.id) { FocusRequester() }
            DisposableEffect(field.id) {
                editFocus[field.id] = editRequester
                onDispose { editFocus.remove(field.id) }
            }
            key(field.id) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            field.name,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (field.isSystem) Badge("Sistema")
                    }
                    val usageText = if (field.usageCount == 1) "1 uso" else "${field.usageCount} usos"
                    Text(
                        "${fieldTypeLabel(field.fieldType)} · ${if (field.required) "obrigatório" else "opcional"} · posição ${field.position + 1} · $usageText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = { pendingEditFocus = field.id; vm.moveField(field, -1) },
                            enabled = index > 0,
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Mover campo ${field.name} para cima")
                        }
                        IconButton(
                            onClick = { pendingEditFocus = field.id; vm.moveField(field, 1) },
                            enabled = index < fields.lastIndex,
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Mover campo ${field.name} para baixo")
                        }
                        val editLabel = if (state.expandedFieldKey == field.id) "Fechar" else "Editar"
                        SecondaryButton(
                            text = editLabel,
                            onClick = { pendingEditFocus = field.id; onToggleField(field.id) },
                            modifier = Modifier
                                .focusRequester(editRequester)
                                .semantics { contentDescription = "$editLabel campo ${field.name}" },
                        )
                        if (!field.isSystem) {
                            GhostButton(
                                text = "Excluir campo",
                                onClick = { vm.requestDeleteField(field) },
                                modifier = Modifier.semantics { contentDescription = "Excluir campo ${field.name}" },
                            )
                        }
                    }
                    if (state.expandedFieldKey == field.id) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        FieldEditorForm(
                            existing = field,
                            allTags = state.allTags,
                            errors = state.fieldErrors,
                            generalError = state.fieldGeneralError,
                            saving = state.savingField,
                            onSave = { create, update -> vm.saveField(field.id, create, update) },
                            onCancel = { vm.closeFieldForm() },
                            onDirtyChange = { vm.setDirty("field", it) },
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun ViewsTab(
    views: List<ImageView>,
    itemCount: Int,
    state: TypeEditorUiState,
    vm: TypeEditorViewModel,
) {
    var newViewName by remember { mutableStateOf("") }
    var sawAddition by remember { mutableStateOf(views.size) }
    LaunchedEffect(views.size) {
        if (views.size > sawAddition) newViewName = ""
        sawAddition = views.size
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Views de imagem (máx. 10). Cada item exige uma imagem por view.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (itemCount > 0) {
            Text(
                "Adicionar uma view nova deixa os $itemCount itens existentes com imagem pendente.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        views.forEachIndexed { index, view ->
            key(view.id) {
            ViewEditorRow(
                view = view,
                index = index,
                total = views.size,
                saving = state.savingView,
                error = state.viewErrors["view_${view.id}"],
                onNameDirty = { vm.setDirty("view_${view.id}", it) },
                onSave = { name -> vm.renameView(view, name) },
                onMoveUp = { vm.moveView(view, -1) },
                onMoveDown = { vm.moveView(view, 1) },
                onDelete = { vm.requestDeleteView(view) },
            )
            }
        }
        Text("Adicionar view", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        CollectorTextField(
            value = newViewName,
            onValueChange = { newViewName = it },
            label = "Nome da nova view",
            required = true,
            error = state.viewErrors["name"] ?: state.viewErrors["_general"],
            enabled = !state.savingView,
        )
        SecondaryButton(
            text = "Adicionar view",
            onClick = { vm.requestAddView(newViewName) },
            enabled = newViewName.isNotBlank() && views.size < 10 && !state.savingView,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ViewEditorRow(
    view: ImageView,
    index: Int,
    total: Int,
    saving: Boolean,
    error: String?,
    onNameDirty: (Boolean) -> Unit,
    onSave: (String) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember(view.id, view.name) { mutableStateOf(view.name) }
    val dirty = name.trim() != view.name
    LaunchedEffect(dirty) { onNameDirty(dirty) }
    DisposableEffect(view.id) { onDispose { onNameDirty(false) } }
    val canDelete = total > 1 && view.usageCount == 0
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CollectorTextField(
                value = name,
                onValueChange = { name = it },
                label = "Nome da view",
                error = error,
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(
                    onClick = onMoveUp,
                    enabled = index > 0 && !saving,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Mover view ${view.name} para cima")
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = index < total - 1 && !saving,
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Mover view ${view.name} para baixo")
                }
                if (dirty) {
                    PrimaryButton(
                        "Salvar view",
                        onClick = { onSave(name.trim()) },
                        enabled = !saving,
                        loading = saving,
                        modifier = Modifier.semantics { contentDescription = "Salvar view ${view.name}" },
                    )
                }
                GhostButton(
                    text = "Excluir view",
                    onClick = onDelete,
                    enabled = canDelete && !saving,
                    modifier = Modifier.semantics { contentDescription = "Excluir view ${view.name}" },
                )
            }
            if (!canDelete) {
                Text(
                    if (total <= 1) "Última view: não pode ser excluída." else "Possui ${view.usageCount} imagem(ns): não pode ser excluída.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SettingsTab(
    typeName: String,
    typeDescription: String?,
    itemCount: Int,
    state: TypeEditorUiState,
    vm: TypeEditorViewModel,
) {
    var name by remember(typeName) { mutableStateOf(typeName) }
    var description by remember(typeName, typeDescription) { mutableStateOf(typeDescription ?: "") }
    val initialDescription = typeDescription ?: ""
    val dirty = name.trim() != typeName || description.trim() != initialDescription
    LaunchedEffect(dirty) { vm.setDirty("type", dirty) }
    DisposableEffect(typeName) { onDispose { vm.setDirty("type", false) } }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Dados do tipo", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        if (state.typeError != null) ErrorBanner(state.typeError!!)
        CollectorTextField(
            value = name,
            onValueChange = { name = it },
            label = "Nome",
            required = true,
            error = state.typeErrors["name"],
            enabled = !state.savingType,
        )
        CollectorTextField(
            value = description,
            onValueChange = { description = it },
            label = "Descrição",
            singleLine = false,
            error = state.typeErrors["description"],
            enabled = !state.savingType,
        )
        PrimaryButton(
            text = if (state.savingType) "Salvando…" else "Salvar dados",
            onClick = { vm.saveTypeData(name, description) },
            enabled = dirty && !state.savingType,
            loading = state.savingType,
        )

        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Zona de risco", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                Text(
                    if (itemCount > 0) {
                        "Este tipo possui $itemCount item(ns). A exclusão forçada remove o tipo, os itens, os valores e as imagens desse tipo de forma irreversível."
                    } else {
                        "Excluir o tipo remove seus campos e views. Não há itens neste tipo."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                DangerButton(
                    text = "Excluir tipo",
                    onClick = {
                        if (itemCount > 0) vm.openForcedDelete() else vm.requestSimpleDeleteType()
                    },
                    enabled = !state.deletingType,
                )
            }
        }
    }
}

@Composable
private fun ForcedDeleteDialog(
    typeName: String,
    itemCount: Int,
    deleting: Boolean,
    error: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    var typed by remember { mutableStateOf("") }
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { androidx.compose.runtime.withFrameNanos { }; nameFocus.requestFocus() } }
    val matches = typed.trim().equals(typeName.trim(), ignoreCase = true)
    ConfirmDialog(
        title = "Exclusão forçada",
        message = "Digite o nome do tipo \"$typeName\" para excluir $itemCount item(ns), seus valores e imagens. Esta ação não pode ser desfeita.",
        confirmLabel = if (deleting) "Excluindo…" else "Excluir tudo",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        confirmEnabled = matches && !deleting,
        focusExtraOnOpen = true,
        extraContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (error != null) ErrorBanner(error)
                CollectorTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = "Nome do tipo",
                    required = true,
                    enabled = !deleting,
                    error = if (typed.isNotEmpty() && !matches) "O nome não corresponde ao tipo." else null,
                    focusRequester = nameFocus,
                )
            }
        },
    )
}
