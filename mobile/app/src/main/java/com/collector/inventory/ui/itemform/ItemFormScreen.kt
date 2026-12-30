package com.collector.inventory.ui.itemform

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.pluralStringResource
import com.collector.inventory.R
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.collector.inventory.AppContainer
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.ui.components.BooleanField
import com.collector.inventory.ui.components.CollectorTextField
import com.collector.inventory.ui.components.DateField
import com.collector.inventory.ui.components.DiscardChangesDialog
import com.collector.inventory.ui.components.ErrorBanner
import com.collector.inventory.ui.components.ErrorSummary
import com.collector.inventory.ui.components.GhostButton
import com.collector.inventory.ui.components.LocalImage
import com.collector.inventory.ui.components.PrimaryButton
import com.collector.inventory.ui.components.rememberImageFile
import com.collector.inventory.ui.components.SecondaryButton
import com.collector.inventory.ui.components.SelectField
import com.collector.inventory.ui.components.TagsField
import com.collector.inventory.ui.theme.LocalCollectorColors
import com.collector.inventory.ui.theme.LocalLayoutClass
import com.collector.inventory.ui.theme.LayoutClass
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemFormScreen(
    container: AppContainer,
    argTypeId: Int?,
    itemId: Int?,
    navController: NavHostController,
    savedStateHandle: SavedStateHandle,
) {
    val vm: ItemFormViewModel = viewModel(
        key = "item-form-${itemId ?: "new"}-${argTypeId ?: 0}",
        factory = ItemFormViewModel.Factory(container, savedStateHandle, argTypeId, itemId),
    )
    val state by vm.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val focusMap = remember { mutableStateMapOf<String, FocusRequester>() }
    val bringMap = remember { mutableStateMapOf<String, BringIntoViewRequester>() }
    val configuration = LocalConfiguration.current
    val layout = LocalLayoutClass.current
    val stackedActions = configuration.screenWidthDp < 360 || configuration.fontScale >= 1.5f

    fun focusKey(key: String?) {
        if (key == null) return
        scope.launch {
            bringMap[key]?.bringIntoView()
            delay(30)
            runCatching { focusMap[key]?.requestFocus() }
        }
    }

    LaunchedEffect(state.savedEvent) {
        val event = state.savedEvent
        if (event != null) {
            navController.previousBackStackEntry?.savedStateHandle?.set("catalog_event", event)
            navController.popBackStack()
        }
    }
    LaunchedEffect(state.discarded) {
        if (state.discarded) navController.popBackStack()
    }
    LaunchedEffect(state.focusErrorToken) {
        if (state.focusErrorToken > 0) focusKey(state.focusErrorKey)
    }
    LaunchedEffect(state.banner) {
        state.banner?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearBanner()
        }
    }

    BackHandler(enabled = state.isSaving) { }
    BackHandler(enabled = !state.isSaving && state.isDirty) { vm.requestDiscard() }

    if (state.showDiscard) {
        DiscardChangesDialog(
            onContinueEditing = { vm.dismissDiscard() },
            onDiscard = { vm.discard() },
            onSave = {
                vm.dismissDiscard()
                vm.save()
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (itemId == null) "Novo item" else "Editar item",
                        modifier = Modifier.semantics { heading() },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (state.isSaving) return@IconButton
                            if (state.isDirty) vm.requestDiscard() else navController.popBackStack()
                        },
                        enabled = !state.isSaving,
                    ) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Voltar")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (!state.loading && state.loadError == null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp,
                    shadowElevation = 4.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (state.missingImageCount > 0) {
                            val firstMissing = state.slots.firstOrNull { it.existingKey == null && it.stagedKey == null && !it.loading }
                            TextButton(
                                onClick = { focusKey(firstMissing?.let { "image_${it.view.id}" }) },
                                modifier = Modifier.sizeIn(minHeight = 48.dp),
                            ) {
                                val missingText = pluralStringResource(R.plurals.missing_images, state.missingImageCount, state.missingImageCount)
                                Text(
                                    missingText,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.semantics {
                                        contentDescription = "$missingText — ir para o primeiro slot pendente"
                                    },
                                )
                            }
                        }
                        if (stackedActions) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                PrimaryButton(
                                    text = if (state.isSaving) "Salvando…" else "Salvar item",
                                    onClick = { vm.save() },
                                    enabled = !state.isSaving,
                                    loading = state.isSaving,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                SecondaryButton(
                                    text = "Cancelar",
                                    onClick = {
                                        if (state.isDirty) vm.requestDiscard() else navController.popBackStack()
                                    },
                                    enabled = !state.isSaving,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                SecondaryButton(
                                    text = "Cancelar",
                                    onClick = {
                                        if (state.isDirty) vm.requestDiscard() else navController.popBackStack()
                                    },
                                    enabled = !state.isSaving,
                                    modifier = Modifier.weight(1f),
                                )
                                PrimaryButton(
                                    text = if (state.isSaving) "Salvando…" else "Salvar item",
                                    onClick = { vm.save() },
                                    enabled = !state.isSaving,
                                    loading = state.isSaving,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        when {
            state.loading -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(
                    "Carregando…",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            state.loadError != null -> Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ErrorBanner(state.loadError ?: "Não foi possível carregar o item.")
                SecondaryButton("Voltar", onClick = { navController.popBackStack() })
            }
            else -> {
                val hasNameField = state.fields.any { it.systemKey == SystemKeys.NAME }
                val content: @Composable () -> Unit = {
                    val scroll = rememberScrollState()
                    Box(
                        modifier = Modifier.fillMaxSize().padding(padding),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .verticalScroll(scroll)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.summaryErrors.isNotEmpty()) {
                            ErrorSummary(
                                errors = state.summaryErrors,
                                onErrorClick = { key -> focusKey(key) },
                            )
                        }
                        state.generalError?.let { ErrorBanner(it) }
                        val nameKey = "name"
                        val nameReq = remember { FocusRequester() }
                        val nameBring = remember { BringIntoViewRequester() }
                        DisposableEffect(nameKey) {
                            focusMap[nameKey] = nameReq
                            bringMap[nameKey] = nameBring
                            onDispose { focusMap.remove(nameKey); bringMap.remove(nameKey) }
                        }
                        val quantityKey = "quantity"
                        val quantityReq = remember { FocusRequester() }
                        val quantityBring = remember { BringIntoViewRequester() }
                        DisposableEffect(quantityKey) {
                            focusMap[quantityKey] = quantityReq
                            bringMap[quantityKey] = quantityBring
                            onDispose { focusMap.remove(quantityKey); bringMap.remove(quantityKey) }
                        }
                        if (!hasNameField) {
                            NameQuantityBlock(state, vm, nameReq, nameBring, quantityReq)
                        }
                        state.fields.forEach { field ->
                            if (field.systemKey == SystemKeys.NAME) {
                                NameQuantityBlock(state, vm, nameReq, nameBring, quantityReq)
                            } else {
                                val key = "customData.${field.id}"
                                val req = remember(field.id) { FocusRequester() }
                                val bring = remember(field.id) { BringIntoViewRequester() }
                                DisposableEffect(key) {
                                    focusMap[key] = req
                                    bringMap[key] = bring
                                    onDispose { focusMap.remove(key); bringMap.remove(key) }
                                }
                                val snap = state.values[field.id] ?: FieldValueSnapshot()
                                Box(Modifier.bringIntoViewRequester(bring)) {
                                    DynamicFieldControl(
                                        field = field,
                                        snapshot = snap,
                                        error = state.errors[key],
                                        query = state.tagQueries[field.id] ?: "",
                                        allTags = state.allTags,
                                        enabled = !state.isSaving,
                                        focusRequester = req,
                                        onTextChange = { vm.onFieldTextChange(field.id, it) },
                                        onBoolChange = { vm.onFieldBoolChange(field.id, it) },
                                        onTagQueryChange = { vm.onTagQueryChange(field.id, it) },
                                        onAddTag = { vm.onAddTag(field.id, it) },
                                        onRemoveTag = { vm.onRemoveTag(field.id, it) },
                                        onCreateTag = { vm.onCreateTag(field.id, it) },
                                    )
                                }
                            }
                        }
                        Text(
                            "Imagens (${state.slots.count { it.existingKey != null || it.stagedKey != null }} de ${state.slots.size} obrigatórias)",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { heading() }.padding(top = 8.dp),
                        )
                        state.slots.forEach { slot ->
                            val key = "image_${slot.view.id}"
                            val req = remember(slot.view.id) { FocusRequester() }
                            val bring = remember(slot.view.id) { BringIntoViewRequester() }
                            DisposableEffect(key) {
                                focusMap[key] = req
                                bringMap[key] = bring
                                onDispose { focusMap.remove(key); bringMap.remove(key) }
                            }
                            Box(Modifier.bringIntoViewRequester(bring)) {
                                ImageSlotCard(
                                    slot = slot,
                                    container = container,
                                    itemName = state.nameText,
                                    error = state.errors[key] ?: slot.error,
                                    enabled = !state.isSaving,
                                    focusRequester = req,
                                    onPicked = { uri -> vm.onImagePicked(slot.view.id, uri) },
                                    onDiscard = { vm.discardStaged(slot.view.id) },
                                )
                            }
                        }
                    }
                    }
                }
                content()
            }
        }
    }
}

@Composable
private fun NameQuantityBlock(
    state: ItemFormUiState,
    vm: ItemFormViewModel,
    focusRequester: FocusRequester,
    bringIntoViewRequester: BringIntoViewRequester,
    quantityFocusRequester: FocusRequester,
) {
    Column(
        modifier = Modifier.fillMaxWidth().bringIntoViewRequester(bringIntoViewRequester),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CollectorTextField(
            value = state.nameText,
            onValueChange = { vm.onNameChange(it) },
            label = "Nome",
            required = true,
            error = state.errors["name"],
            enabled = !state.isSaving,
            focusRequester = focusRequester,
        )
        val currentQty = state.quantityText.toIntOrNull()
        CollectorTextField(
            value = state.quantityText,
            onValueChange = { vm.onQuantityChange(it) },
            label = "Quantidade",
            error = state.errors["quantity"],
            enabled = !state.isSaving,
            keyboardType = KeyboardType.Number,
            focusRequester = quantityFocusRequester,
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuantityStepButton(
                        symbol = "−",
                        description = "Diminuir quantidade",
                        enabled = !state.isSaving && currentQty != null && currentQty > 1,
                        onClick = {
                            if (currentQty != null && currentQty > 1) vm.onQuantityChange((currentQty - 1).toString())
                        },
                    )
                    QuantityStepButton(
                        symbol = "+",
                        description = "Aumentar quantidade",
                        enabled = !state.isSaving,
                        onClick = {
                            val current = state.quantityText.toIntOrNull() ?: 1
                            vm.onQuantityChange((current + 1).toString())
                        },
                    )
                }
            },
        )
    }
}

@Composable
private fun QuantityStepButton(
    symbol: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalCollectorColors.current
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContentColor = colors.disabled,
        ),
        modifier = Modifier
            .size(48.dp)
            .semantics { contentDescription = description },
    ) {
        Text(symbol, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun DynamicFieldControl(
    field: FieldDefinition,
    snapshot: FieldValueSnapshot,
    error: String?,
    query: String,
    allTags: List<com.collector.inventory.domain.model.Tag>,
    enabled: Boolean,
    focusRequester: FocusRequester,
    onTextChange: (String) -> Unit,
    onBoolChange: (Boolean?) -> Unit,
    onTagQueryChange: (String) -> Unit,
    onAddTag: (Int) -> Unit,
    onRemoveTag: (Int) -> Unit,
    onCreateTag: (String) -> Unit,
) {
    when (field.fieldType) {
        FieldType.TEXT -> CollectorTextField(
            value = snapshot.text,
            onValueChange = onTextChange,
            label = field.name,
            required = field.required,
            error = error,
            enabled = enabled,
            focusRequester = focusRequester,
        )
        FieldType.TEXTAREA -> CollectorTextField(
            value = snapshot.text,
            onValueChange = onTextChange,
            label = field.name,
            required = field.required,
            error = error,
            enabled = enabled,
            singleLine = false,
            imeAction = ImeAction.Default,
            focusRequester = focusRequester,
        )
        FieldType.URL -> CollectorTextField(
            value = snapshot.text,
            onValueChange = onTextChange,
            label = field.name,
            required = field.required,
            error = error,
            enabled = enabled,
            keyboardType = KeyboardType.Uri,
            focusRequester = focusRequester,
        )
        FieldType.INTEGER, FieldType.DECIMAL -> CollectorTextField(
            value = snapshot.text,
            onValueChange = { input ->
                val filtered = input.filter { ch ->
                    ch.isDigit() || ch == '-' || (field.fieldType == FieldType.DECIMAL && (ch == ',' || ch == '.'))
                }
                onTextChange(filtered)
            },
            label = field.name,
            required = field.required,
            error = error,
            enabled = enabled,
            keyboardType = if (field.fieldType == FieldType.DECIMAL) KeyboardType.Decimal else KeyboardType.Number,
            focusRequester = focusRequester,
        )
        FieldType.DATE -> DateField(
            value = snapshot.text,
            onValueChange = onTextChange,
            label = field.name,
            required = field.required,
            optional = !field.required,
            error = error,
            enabled = enabled,
            focusRequester = focusRequester,
        )
        FieldType.BOOLEAN -> BooleanField(
            label = field.name,
            value = snapshot.bool,
            onValueChange = onBoolChange,
            optional = !field.required,
            error = error,
            focusRequester = focusRequester,
        )
        FieldType.SELECT -> SelectField(
            label = field.name,
            options = field.options.orEmpty(),
            selectedId = snapshot.text.takeIf { it.isNotEmpty() },
            onSelect = onTextChange,
            required = field.required,
            error = error,
            enabled = enabled,
            modifier = Modifier.focusRequester(focusRequester),
        )
        FieldType.TAGS -> TagsField(
            label = field.name,
            selectedIds = snapshot.tagIds,
            allTags = allTags,
            query = query,
            onQueryChange = onTagQueryChange,
            onAddTag = onAddTag,
            onCreateTag = onCreateTag,
            onRemoveTag = onRemoveTag,
            required = field.required,
            error = error,
            enabled = enabled,
            focusRequester = focusRequester,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImageSlotCard(
    slot: ImageSlotUi,
    container: AppContainer,
    itemName: String,
    error: String?,
    enabled: Boolean,
    focusRequester: FocusRequester,
    onPicked: (android.net.Uri) -> Unit,
    onDiscard: () -> Unit,
) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(uri)
    }
    val previewFile: File? = rememberImageFile(
        key = slot.stagedKey ?: slot.existingKey,
        imageStore = container.imageStore,
        staging = slot.stagedKey != null,
    )
    val hasImage = slot.existingKey != null || slot.stagedKey != null
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(slot.view.name, style = MaterialTheme.typography.titleSmall)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 200.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (previewFile != null) {
                    LocalImage(
                        file = previewFile,
                        contentDescription = if (itemName.isBlank()) "Prévia — ${slot.view.name}" else "Prévia — ${slot.view.name} de $itemName",
                        modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 200.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 200.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                "Falta imagem: ${slot.view.name}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }
                }
                if (slot.loading) {
                    Text(
                        "Processando imagem…",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val chooseLabel = if (hasImage) "Trocar imagem" else "Escolher imagem"
                SecondaryButton(
                    text = chooseLabel,
                    onClick = {
                        launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    enabled = enabled && !slot.loading,
                    modifier = Modifier
                        .focusRequester(focusRequester)
                        .semantics {
                            contentDescription = "$chooseLabel — ${slot.view.name}"
                            if (error != null) error(error)
                        },
                )
                if (slot.stagedKey != null) {
                    GhostButton(
                        "Descartar nova imagem",
                        onClick = onDiscard,
                        enabled = enabled,
                        modifier = Modifier.semantics { contentDescription = "Descartar nova imagem — ${slot.view.name}" },
                    )
                }
            }
        }
    }
}
