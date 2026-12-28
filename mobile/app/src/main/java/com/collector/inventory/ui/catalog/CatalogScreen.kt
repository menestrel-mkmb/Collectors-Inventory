package com.collector.inventory.ui.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import com.collector.inventory.R
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.collector.inventory.AppContainer
import com.collector.inventory.domain.filters.FilterSpec
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.ItemSummary
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.domain.model.Tag
import com.collector.inventory.ui.components.Badge
import com.collector.inventory.ui.components.ConfirmDialog
import com.collector.inventory.ui.components.ErrorBanner
import com.collector.inventory.ui.components.LocalImage
import com.collector.inventory.ui.components.PrimaryButton
import com.collector.inventory.ui.components.SecondaryButton
import com.collector.inventory.ui.components.SkeletonBox
import com.collector.inventory.ui.components.isoToDisplayDate
import com.collector.inventory.ui.navigation.CatalogRoute
import com.collector.inventory.ui.navigation.ItemFormEditRoute
import com.collector.inventory.ui.navigation.ItemFormNewRoute
import com.collector.inventory.ui.navigation.TypesRoute
import com.collector.inventory.ui.theme.LocalLayoutClass
import com.collector.inventory.ui.theme.LayoutClass
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

private fun filterChipLabel(spec: FilterSpec, fields: List<FieldDefinition>, tags: List<Tag>): String {
    val field = fields.firstOrNull { it.id == spec.fieldId }
    val fieldName = field?.name ?: "Campo"
    val op = opLabel(spec.op)
    val valueText = when {
        spec.value is kotlinx.serialization.json.JsonArray -> (spec.value as kotlinx.serialization.json.JsonArray).map { el ->
            val raw = el.jsonPrimitive.content
            if (field?.fieldType == FieldType.DATE) isoToDisplayDate(raw) else raw
        }.joinToString(", ")
        field?.fieldType == FieldType.SELECT -> {
            val id = (spec.value as? JsonPrimitive)?.content ?: ""
            field.options?.firstOrNull { it.id == id }?.label ?: id
        }
        field?.fieldType == FieldType.TAGS -> {
            val id = (spec.value as? JsonPrimitive)?.content?.toIntOrNull()
            tags.firstOrNull { it.id == id }?.name ?: id?.toString().orEmpty()
        }
        field?.fieldType == FieldType.BOOLEAN -> if ((spec.value as? JsonPrimitive)?.content == "true") "Sim" else "Não"
        field?.fieldType == FieldType.DATE -> isoToDisplayDate((spec.value as? JsonPrimitive)?.content ?: "")
        else -> (spec.value as? JsonPrimitive)?.content ?: ""
    }
    return "$fieldName $op: $valueText"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogScreen(
    container: AppContainer,
    typeId: Int,
    navController: NavHostController,
    savedStateHandle: SavedStateHandle,
) {
    val vm: CatalogViewModel = viewModel(
        key = "catalog-$typeId",
        factory = CatalogViewModel.Factory(container, savedStateHandle, typeId),
    )
    val state by vm.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val gridState = rememberLazyGridState()
    val filtersFocus = remember { FocusRequester() }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val layout = LocalLayoutClass.current
    val singleColumn = layout == LayoutClass.Compact || layout == LayoutClass.CompactHeight ||
        layout == LayoutClass.Medium || configuration.fontScale >= 1.5f

    LaunchedEffect(typeId) { container.setLastTypeId(typeId) }
    LaunchedEffect(Unit) {
        val pending = savedStateHandle.remove<String>("catalog_event")
        if (pending != null) vm.onExternalEvent(pending)
    }
    val eventFlow = remember(savedStateHandle) {
        savedStateHandle.getStateFlow<String?>("catalog_event", null)
    }
    val event by eventFlow.collectAsState()
    LaunchedEffect(event) {
        val pending = event
        if (pending != null) {
            savedStateHandle.remove<String>("catalog_event")
            vm.onExternalEvent(pending)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!state.loading) vm.refreshAll()
    }
    LaunchedEffect(state.snackbar) {
        state.snackbar?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearSnackbar()
        }
    }
    LaunchedEffect(state.scrollResetToken) {
        if (state.scrollResetToken > 0) gridState.scrollToItem(0)
    }
    LaunchedEffect(state.refreshCountToken) {
        if (state.refreshCountToken > 0) runCatching { filtersFocus.requestFocus() }
    }
    LaunchedEffect(state.highlightItemId) {
        if (state.highlightItemId != null) {
            val index = state.items.indexOfFirst { it.item.id == state.highlightItemId }
            if (index >= 0) gridState.animateScrollToItem(index)
            vm.clearHighlight()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    var menuOpen by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { menuOpen = true }) {
                            Text(
                                (state.detail?.type?.name ?: "Catálogo") + " ▾",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.semantics { heading() },
                            )
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            state.types.forEach { summary ->
                                DropdownMenuItem(
                                    text = { Text(summary.type.name) },
                                    onClick = {
                                        menuOpen = false
                                        if (summary.type.id != typeId) {
                                            container.setLastTypeId(summary.type.id)
                                            navController.navigate(CatalogRoute(summary.type.id)) {
                                                popUpTo<CatalogRoute> { inclusive = true }
                                                launchSingleTop = true
                                            }
                                        }
                                    },
                                    modifier = Modifier.sizeIn(minHeight = 48.dp),
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Gerenciar tipos…") },
                                onClick = {
                                    menuOpen = false
                                    navController.navigate(TypesRoute)
                                },
                                modifier = Modifier.sizeIn(minHeight = 48.dp),
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (navController.previousBackStackEntry != null) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Voltar")
                        }
                    }
                },
                actions = {
                    TextButton(
                        onClick = { vm.openFilters() },
                        modifier = Modifier.focusRequester(filtersFocus).sizeIn(minHeight = 48.dp),
                    ) {
                        Text(if (state.filters.isEmpty()) "Filtros" else "Filtros (${state.filters.size})")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (state.error != null) {
                ErrorBanner(
                    message = state.error ?: "",
                    actionLabel = "Tentar novamente",
                    onAction = { vm.retry() },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = state.queryInput,
                    onValueChange = { vm.onQueryInputChange(it) },
                    label = { Text("Buscar por nome") },
                    singleLine = true,
                    trailingIcon = {
                        if (state.queryInput.isNotEmpty()) {
                            IconButton(onClick = { vm.clearSearch() }) {
                                Icon(Icons.Default.Close, contentDescription = "Limpar busca")
                            }
                        }
                    },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { vm.applySearch() }),
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton(text = "Buscar", onClick = { vm.applySearch() })
            }
            if (state.filters.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.filters.forEachIndexed { index, spec ->
                        FilterChip(
                            selected = false,
                            onClick = { vm.removeFilter(index) },
                            label = { Text(filterChipLabel(spec, state.fields, state.allTags) + " ×") },

                        )
                    }
                    TextButton(onClick = { vm.clearFilters() }) { Text("Limpar filtros") }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val pluralQty = state.totalItems.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                Text(
                    pluralStringResource(R.plurals.items_count, pluralQty, state.totalItems) + " · " +
                        pluralStringResource(R.plurals.pieces_count, pluralQty, state.totalQuantity),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                PrimaryButton("Novo item", onClick = {
                    navController.navigate(ItemFormNewRoute(typeId))
                })
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.loading && state.items.isEmpty() -> Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SkeletonBox(height = 96.dp)
                        SkeletonBox(height = 96.dp)
                        SkeletonBox(height = 96.dp)
                    }
                    state.items.isEmpty() && state.error == null -> Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val filtered = state.appliedQuery.isNotBlank() || state.filters.isNotEmpty()
                        Text(
                            if (filtered) "Nenhum item encontrado" else "Nenhum item ainda",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (filtered) {
                            SecondaryButton("Limpar filtros", onClick = { vm.clearAllFilters() })
                        } else {
                            PrimaryButton("Cadastrar primeiro item", onClick = { navController.navigate(ItemFormNewRoute(typeId)) })
                        }
                    }
                    else -> LazyVerticalGrid(
                        columns = GridCells.Fixed(if (singleColumn) 1 else 2),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(state.items, key = { it.item.id }) { summary ->
                            ItemCard(
                                summary = summary,
                                fields = state.fields,
                                views = state.views,
                                thumbnailFile = summary.thumbnailKey?.let { container.imageStore.resolve(it) },
                                onOpen = { navController.navigate(ItemFormEditRoute(summary.item.id)) },
                                onDelete = { vm.requestDelete(summary) },
                            )
                        }
                    }
                }
            }
            if (state.totalItems > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SecondaryButton("Anterior", onClick = { vm.goToPage(state.page - 1) }, enabled = state.page > 1)
                    Text("Página ${state.page} de ${state.totalPages}", style = MaterialTheme.typography.labelMedium)
                    SecondaryButton("Próxima", onClick = { vm.goToPage(state.page + 1) }, enabled = state.page < state.totalPages)
                }
            }
        }
    }

    if (state.showFilters) {
        FilterDialog(
            fields = state.filterableFields,
            allTags = state.allTags,
            initialFilters = state.filters,
            error = state.filterError,
            onApply = { vm.applyFilters(it) },
            onDismiss = { vm.closeFilters() },
        )
    }
    state.deleteTarget?.let { target ->
        ConfirmDialog(
            title = "Excluir item",
            message = "Excluir \"${target.item.name}\" (${target.item.quantity} un.)? As imagens serão apagadas e os vínculos do item com tags serão removidos; as tags globais permanecem.",
            confirmLabel = if (state.deleting) "Excluindo…" else "Excluir item",
            onConfirm = { vm.confirmDelete() },
            onDismiss = { vm.dismissDelete() },
            confirmEnabled = !state.deleting,
        )
    }
}

@Composable
private fun ItemCard(
    summary: ItemSummary,
    fields: List<FieldDefinition>,
    views: List<com.collector.inventory.domain.model.ImageView>,
    thumbnailFile: File?,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val conservationField = fields.firstOrNull { it.systemKey == SystemKeys.CONSERVATION }
    val conservationLabel = conservationField?.let { field ->
        val id = (summary.item.customData[field.id.toString()] as? JsonPrimitive)?.content
        field.options?.firstOrNull { it.id == id }?.label
    }
    val missingView = views.firstOrNull { view -> summary.images.none { it.imageViewId == view.id } }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (thumbnailFile != null) {
                LocalImage(
                    file = thumbnailFile,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)
                        .semantics {
                            contentDescription = missingView?.let { "Imagem pendente: ${it.name}" } ?: "Sem imagem"
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Pendente", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClickLabel = "Editar ${summary.item.name}", onClick = onOpen)
                    .sizeIn(minHeight = 48.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(summary.item.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    conservationLabel?.let { Badge(it) }
                    Text("${summary.item.quantity} un.", style = MaterialTheme.typography.labelMedium)
                }
                if (summary.tags.isNotEmpty()) {
                    val shown = summary.tags.take(3).joinToString(" · ") { it.name }
                    val extra = if (summary.tags.size > 3) " +${summary.tags.size - 3}" else ""
                    Text(
                        "$shown$extra",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                missingView?.let {
                    Text(
                        "Imagem pendente: ${it.name}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Mais ações de ${summary.item.name}")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Editar") },
                        onClick = { menuOpen = false; onOpen() },
                        modifier = Modifier.sizeIn(minHeight = 48.dp),
                    )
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
