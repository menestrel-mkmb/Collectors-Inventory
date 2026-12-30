package com.collector.inventory.ui.itemform

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.collector.inventory.AppContainer
import com.collector.inventory.core.AppLogger
import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.ImageView
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.domain.model.Tag
import com.collector.inventory.domain.service.ItemCreateInput
import com.collector.inventory.domain.service.ItemUpdateInput
import com.collector.inventory.ui.components.displayToIsoDate
import com.collector.inventory.ui.components.isoToDisplayDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.math.BigDecimal
import java.util.UUID
import com.collector.inventory.ui.dataCall

@Serializable
data class FieldValueSnapshot(
    val text: String = "",
    val bool: Boolean? = null,
    val tagIds: List<Int> = emptyList(),
)

@Serializable
data class FormSnapshot(
    val name: String = "",
    val quantity: String = "1",
    val fields: Map<Int, FieldValueSnapshot> = emptyMap(),
)

@Serializable
data class ItemFormDraft(
    val typeId: Int,
    val itemId: Int? = null,
    val baseline: FormSnapshot,
    val current: FormSnapshot,
    val stagedKeys: Map<Int, String> = emptyMap(),
    val savedAt: Long = 0,
)

data class ImageSlotUi(
    val view: ImageView,
    val existingKey: String? = null,
    val stagedKey: String? = null,
    val error: String? = null,
    val loading: Boolean = false,
)

data class ItemFormUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val typeId: Int = 0,
    val itemId: Int? = null,
    val typeName: String = "",
    val fields: List<FieldDefinition> = emptyList(),
    val views: List<ImageView> = emptyList(),
    val nameText: String = "",
    val quantityText: String = "1",
    val values: Map<Int, FieldValueSnapshot> = emptyMap(),
    val slots: List<ImageSlotUi> = emptyList(),
    val isDirty: Boolean = false,
    val isSaving: Boolean = false,
    val errors: Map<String, String> = emptyMap(),
    val summaryErrors: List<Pair<String, String>> = emptyList(),
    val generalError: String? = null,
    val showDiscard: Boolean = false,
    val savedEvent: String? = null,
    val discarded: Boolean = false,
    val allTags: List<Tag> = emptyList(),
    val tagQueries: Map<Int, String> = emptyMap(),
    val focusErrorKey: String? = null,
    val focusErrorToken: Int = 0,
    val banner: String? = null,
) {
    val missingImageCount: Int
        get() = slots.count { it.existingKey == null && it.stagedKey == null && !it.loading }
}

class ItemFormViewModel(
    private val container: AppContainer,
    private val savedStateHandle: SavedStateHandle,
    private val argTypeId: Int?,
    private val itemId: Int?,
) : ViewModel() {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _state = MutableStateFlow(ItemFormUiState())
    val state: StateFlow<ItemFormUiState> = _state.asStateFlow()

    private val draftId: String = savedStateHandle.get<String>("draft_id") ?: UUID.randomUUID().toString().also {
        savedStateHandle["draft_id"] = it
    }
    private var baseline: FormSnapshot = FormSnapshot()
    private var current: FormSnapshot = FormSnapshot()
    private var stagedKeys: Map<Int, String> = emptyMap()
    private var saveDraftJob: Job? = null
    private var loaded = false

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            dataCall {
                val item = itemId?.let { container.itemService.getItem(it) }
                val typeId = item?.item?.collectionTypeId ?: argTypeId ?: error("Tipo ausente")
                val detail = container.collectionTypeService.getTypeDetail(typeId)
                val tags = container.tagService.list(null)
                Triple(item, detail, tags)
            }.onSuccess { (item, detail, tags) ->
                val values = linkedMapOf<Int, FieldValueSnapshot>()
                val nameField = detail.fields.firstOrNull { it.systemKey == SystemKeys.NAME }
                var initialName = ""
                if (item != null) {
                    initialName = item.item.name
                    for (field in detail.fields) {
                        if (field.systemKey == SystemKeys.NAME) continue
                        val raw = item.item.customData[field.id.toString()]
                        values[field.id] = when (field.fieldType) {
                            FieldType.BOOLEAN -> FieldValueSnapshot(bool = (raw as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull)
                            FieldType.TAGS -> FieldValueSnapshot(
                                tagIds = (raw as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.content?.toIntOrNull() }.orEmpty(),
                            )
                            FieldType.DATE -> FieldValueSnapshot(text = (raw as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { isoToDisplayDate(it) }.orEmpty())
                            FieldType.SELECT, FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL -> FieldValueSnapshot(text = (raw as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty())
                            FieldType.INTEGER, FieldType.DECIMAL -> FieldValueSnapshot(text = (raw as? JsonPrimitive)?.takeIf { !it.isString }?.content.orEmpty())
                        }
                    }
                    // New required fields with defaults are prefilled on edit as well.
                    for (field in detail.fields) {
                        if (field.systemKey == SystemKeys.NAME) continue
                        val snap = values[field.id] ?: FieldValueSnapshot()
                        if (snap.isEmpty() && field.required && field.defaultValue != null) {
                            values[field.id] = snapshotFromDefault(field, field.defaultValue)
                        } else if (field.id !in values) {
                            values[field.id] = snap
                        }
                    }
                } else {
                    initialName = (nameField?.defaultValue as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
                    for (field in detail.fields) {
                        if (field.systemKey == SystemKeys.NAME) continue
                        values[field.id] = if (field.required && field.defaultValue != null) snapshotFromDefault(field, field.defaultValue) else FieldValueSnapshot()
                    }
                }
                val existingImages = item?.images?.associateBy { it.imageViewId }.orEmpty()
                var slots = detail.views.map { view ->
                    val existing = existingImages[view.id]
                    ImageSlotUi(
                        view = view,
                        existingKey = existing?.filePath?.takeIf { container.imageStore.resolve(it) != null },
                    )
                }
                val initialSnapshot = FormSnapshot(
                    name = initialName,
                    quantity = item?.item?.quantity?.toString() ?: "1",
                    fields = values,
                )
                var restoredCurrent = initialSnapshot
                var restoredStaged: Map<Int, String> = emptyMap()
                var slotErrors: Map<Int, String> = emptyMap()
                val draftRaw = withContext(Dispatchers.IO) { container.draftStore.load(draftId) }
                if (draftRaw != null) {
                    val draft = runCatching { json.decodeFromString(ItemFormDraft.serializer(), draftRaw) }.getOrNull()
                    if (draft != null && draft.typeId == detail.type.id && draft.itemId == itemId) {
                        baseline = draft.baseline
                        restoredCurrent = draft.current
                        // keep values for fields that still exist
                        val known = detail.fields.filter { it.systemKey != SystemKeys.NAME }.map { it.id }.toSet()
                        restoredCurrent = restoredCurrent.copy(fields = restoredCurrent.fields.filterKeys { it in known })
                        restoredStaged = draft.stagedKeys.filter { (_, key) -> container.imageStore.stagingFile(key) != null }
                        slotErrors = draft.stagedKeys.filter { (viewId, key) -> viewId in slots.map { it.view.id } && container.imageStore.stagingFile(key) == null }
                            .mapValues { (_, _) -> "Imagem temporária expirada. Escolha novamente." }
                    } else {
                        baseline = initialSnapshot
                    }
                } else {
                    baseline = initialSnapshot
                }
                if (draftRaw == null || restoredCurrent === initialSnapshot) baseline = initialSnapshot
                // recompute existing slot state for restored staged keys
                slots = slots.map { slot ->
                    ImageSlotUi(
                        view = slot.view,
                        existingKey = slot.existingKey,
                        stagedKey = restoredStaged[slot.view.id],
                        error = slotErrors[slot.view.id],
                    )
                }
                current = restoredCurrent
                stagedKeys = restoredStaged
                _state.value = ItemFormUiState(
                    loading = false,
                    typeId = detail.type.id,
                    itemId = itemId,
                    typeName = detail.type.name,
                    fields = detail.fields,
                    views = detail.views,
                    nameText = restoredCurrent.name,
                    quantityText = restoredCurrent.quantity,
                    values = restoredCurrent.fields,
                    slots = slots,
                    isDirty = restoredCurrent != baseline,
                    allTags = tags,
                )
                loaded = true
            }.onFailure { e ->
                _state.value = _state.value.copy(
                    loading = false,
                    loadError = (e as? DomainError)?.message ?: "Não foi possível carregar o formulário.",
                )
            }
        }
    }

    private fun FieldValueSnapshot.isEmpty(): Boolean =
        text.isBlank() && bool == null && tagIds.isEmpty()

    private fun snapshotFromDefault(field: FieldDefinition, default: JsonElement): FieldValueSnapshot =
        when (field.fieldType) {
            FieldType.BOOLEAN -> FieldValueSnapshot(bool = (default as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull)
            FieldType.TAGS -> FieldValueSnapshot(tagIds = (default as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.content?.toIntOrNull() }.orEmpty())
            FieldType.DATE -> FieldValueSnapshot(text = (default as? JsonPrimitive)?.takeIf { it.isString }?.content?.let { isoToDisplayDate(it) }.orEmpty())
            FieldType.SELECT -> FieldValueSnapshot(text = (default as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty())
            FieldType.TEXT, FieldType.TEXTAREA, FieldType.URL -> FieldValueSnapshot(text = (default as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty())
            FieldType.INTEGER, FieldType.DECIMAL -> FieldValueSnapshot(text = (default as? JsonPrimitive)?.takeIf { !it.isString }?.content.orEmpty())
        }

    private fun updateSnapshot(mutator: (FormSnapshot) -> FormSnapshot) {
        if (!loaded) return
        current = mutator(current)
        _state.value = _state.value.copy(
            nameText = current.name,
            quantityText = current.quantity,
            values = current.fields,
            isDirty = current != baseline,
        )
        scheduleDraftSave()
    }

    private fun scheduleDraftSave() {
        saveDraftJob?.cancel()
        val draft = ItemFormDraft(
            typeId = _state.value.typeId,
            itemId = _state.value.itemId,
            baseline = baseline,
            current = current,
            stagedKeys = stagedKeys,
            savedAt = System.currentTimeMillis(),
        )
        saveDraftJob = viewModelScope.launch {
            delay(300)
            withContext(Dispatchers.IO) {
                runCatching { container.draftStore.save(draftId, json.encodeToString(ItemFormDraft.serializer(), draft)) }
            }
        }
    }

    fun onNameChange(value: String) {
        if (_state.value.isSaving) return
        updateSnapshot { it.copy(name = value) }
    }

    fun onQuantityChange(value: String) {
        if (_state.value.isSaving) return
        if (value.any { !it.isDigit() }) return
        updateSnapshot { it.copy(quantity = value) }
    }

    fun onFieldTextChange(fieldId: Int, text: String) {
        if (_state.value.isSaving) return
        updateSnapshot { snapshot ->
            val prev = snapshot.fields[fieldId] ?: FieldValueSnapshot()
            snapshot.copy(fields = snapshot.fields + (fieldId to prev.copy(text = text)))
        }
    }

    fun onFieldBoolChange(fieldId: Int, bool: Boolean?) {
        if (_state.value.isSaving) return
        updateSnapshot { snapshot ->
            val prev = snapshot.fields[fieldId] ?: FieldValueSnapshot()
            snapshot.copy(fields = snapshot.fields + (fieldId to prev.copy(bool = bool)))
        }
    }

    fun onTagQueryChange(fieldId: Int, query: String) {
        _state.value = _state.value.copy(tagQueries = _state.value.tagQueries + (fieldId to query))
    }

    fun onAddTag(fieldId: Int, tagId: Int) {
        if (_state.value.isSaving) return
        updateSnapshot { snapshot ->
            val prev = snapshot.fields[fieldId] ?: FieldValueSnapshot()
            if (tagId in prev.tagIds) snapshot
            else snapshot.copy(fields = snapshot.fields + (fieldId to prev.copy(tagIds = prev.tagIds + tagId)))
        }
        onTagQueryChange(fieldId, "")
    }

    fun onRemoveTag(fieldId: Int, tagId: Int) {
        if (_state.value.isSaving) return
        updateSnapshot { snapshot ->
            val prev = snapshot.fields[fieldId] ?: FieldValueSnapshot()
            snapshot.copy(fields = snapshot.fields + (fieldId to prev.copy(tagIds = prev.tagIds - tagId)))
        }
    }

    fun onCreateTag(fieldId: Int, name: String) {
        viewModelScope.launch {
            dataCall { container.tagService.getOrCreate(name) }
                .onSuccess { tag ->
                    val tags = dataCall { container.tagService.list(null) }.getOrDefault(_state.value.allTags)
                    _state.value = _state.value.copy(allTags = if (tags.none { it.id == tag.id }) tags + tag else tags)
                    onAddTag(fieldId, tag.id)
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(banner = (e as? DomainError)?.message ?: "Não foi possível criar a tag.")
                }
        }
    }

    fun onImagePicked(viewId: Int, uri: Uri) {
        val slot = _state.value.slots.firstOrNull { it.view.id == viewId } ?: return
        if (_state.value.isSaving) return
        _state.value = _state.value.copy(
            slots = _state.value.slots.map { if (it.view.id == viewId) it.copy(loading = true, error = null) else it },
        )
        viewModelScope.launch {
            dataCall { container.imageStore.stage(uri) }
                .onSuccess { staged ->
                    val previous = _state.value.slots.firstOrNull { it.view.id == viewId }?.stagedKey
                    if (previous != null && previous != staged.key) {
                        withContext(Dispatchers.IO) { container.imageStore.deleteStaging(previous) }
                    }
                    stagedKeys = stagedKeys + (viewId to staged.key)
                    _state.value = _state.value.copy(
                        slots = _state.value.slots.map {
                            if (it.view.id == viewId) it.copy(loading = false, stagedKey = staged.key, error = null) else it
                        },
                        isDirty = true,
                    )
                    scheduleDraftSave()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        slots = _state.value.slots.map {
                            if (it.view.id == viewId) it.copy(loading = false, error = (e as? DomainError)?.message ?: "Não foi possível usar a imagem.") else it
                        },
                    )
                }
        }
    }

    fun discardStaged(viewId: Int) {
        if (_state.value.isSaving) return
        val slot = _state.value.slots.firstOrNull { it.view.id == viewId } ?: return
        val key = slot.stagedKey ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { container.imageStore.deleteStaging(key) }
            stagedKeys = stagedKeys - viewId
            val updatedSlots = _state.value.slots.map {
                if (it.view.id == viewId) it.copy(stagedKey = null, error = null) else it
            }
            _state.value = _state.value.copy(
                slots = updatedSlots,
                isDirty = current != baseline || updatedSlots.any { it.stagedKey != null },
            )
            scheduleDraftSave()
        }
    }

    fun requestDiscard() {
        if (_state.value.isSaving) return
        _state.value = _state.value.copy(showDiscard = true)
    }

    fun dismissDiscard() { _state.value = _state.value.copy(showDiscard = false) }

    fun discard() {
        saveDraftJob?.cancel()
        val staged = _state.value.slots.mapNotNull { it.stagedKey }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                staged.forEach { container.imageStore.deleteStaging(it) }
                container.draftStore.delete(draftId)
            }
            _state.value = _state.value.copy(showDiscard = false, discarded = true, isDirty = false)
        }
    }

    fun clearBanner() { _state.value = _state.value.copy(banner = null) }

    private fun setErrors(errors: Map<String, String>, summary: List<Pair<String, String>>, general: String?) {
        _state.value = _state.value.copy(
            errors = errors,
            summaryErrors = summary,
            generalError = general,
            focusErrorKey = summary.firstOrNull()?.first ?: errors.keys.firstOrNull(),
            focusErrorToken = _state.value.focusErrorToken + 1,
        )
    }

    fun save() {
        if (_state.value.isSaving) return
        val s = _state.value
        val errors = linkedMapOf<String, String>()
        val summary = mutableListOf<Pair<String, String>>()
        fun addError(key: String, message: String) {
            if (key !in errors) {
                errors[key] = message
                summary += key to message
            }
        }
        val quantity = s.quantityText.trim().toIntOrNull()
        if (quantity == null) addError("quantity", "Quantidade deve ser um número inteiro maior ou igual a 1.")
        val custom = linkedMapOf<String, JsonElement>()
        for (field in s.fields) {
            if (field.systemKey == SystemKeys.NAME) continue
            val snap = s.values[field.id] ?: FieldValueSnapshot()
            val key = "customData.${field.id}"
            val value: JsonElement? = when (field.fieldType) {
                FieldType.TEXT, FieldType.TEXTAREA -> snap.text.takeIf { it.isNotBlank() }?.let { JsonPrimitive(it) }
                FieldType.URL -> snap.text.trim().takeIf { it.isNotEmpty() }?.let { JsonPrimitive(it) }
                FieldType.INTEGER -> {
                    val text = snap.text.trim()
                    if (text.isEmpty()) null else {
                        val parsed = text.toIntOrNull()
                        if (parsed == null) {
                            addError(key, "\"${field.name}\": Informe um número inteiro.")
                            null
                        } else JsonPrimitive(parsed)
                    }
                }
                FieldType.DECIMAL -> {
                    val text = snap.text.trim()
                    if (text.isEmpty()) null else {
                        val parsed = runCatching { BigDecimal(text.replace(',', '.')) }.getOrNull()
                        if (parsed == null) {
                            addError(key, "\"${field.name}\": Informe um número decimal.")
                            null
                        } else JsonPrimitive(parsed)
                    }
                }
                FieldType.DATE -> {
                    val text = snap.text.trim()
                    if (text.isEmpty()) null else {
                        val iso = displayToIsoDate(text)
                        if (iso == null) {
                            addError(key, "\"${field.name}\": Informe uma data válida (dd/mm/aaaa).")
                            null
                        } else JsonPrimitive(iso)
                    }
                }
                FieldType.BOOLEAN -> snap.bool?.let { JsonPrimitive(it) }
                FieldType.SELECT -> snap.text.takeIf { it.isNotBlank() }?.let { JsonPrimitive(it) }
                FieldType.TAGS -> snap.tagIds.takeIf { it.isNotEmpty() }?.let { ids -> JsonArray(ids.map { JsonPrimitive(it) }) }
            }
            if (value != null) custom[field.id.toString()] = value
        }
        if (errors.isNotEmpty()) {
            setErrors(errors, summary, null)
            return
        }
        val uploads = s.slots.mapNotNull { slot -> slot.stagedKey?.let { slot.view.id to it } }.toMap()
        _state.value = s.copy(isSaving = true, errors = emptyMap(), summaryErrors = emptyList(), generalError = null, banner = null)
        viewModelScope.launch {
            val result = dataCall {
                if (s.itemId == null) {
                    container.itemService.createItem(
                        ItemCreateInput(
                            collectionTypeId = s.typeId,
                            name = s.nameText,
                            quantity = quantity,
                            customData = JsonObject(custom),
                            images = uploads,
                        )
                    )
                } else {
                    container.itemService.updateItem(
                        s.itemId,
                        ItemUpdateInput(
                            collectionTypeId = s.typeId,
                            name = s.nameText,
                            quantity = quantity,
                            customData = JsonObject(custom),
                            images = uploads,
                        )
                    )
                }
            }
            result.onSuccess { saved ->
                saveDraftJob?.cancel()
                withContext(Dispatchers.IO) { runCatching { container.draftStore.delete(draftId) } }
                stagedKeys = emptyMap()
                _state.value = _state.value.copy(
                    isSaving = false,
                    isDirty = false,
                    savedEvent = (if (s.itemId == null) "item_created:" else "item_updated:") + saved.item.id,
                )
            }.onFailure { e ->
                val domain = e as? DomainError
                val map = linkedMapOf<String, String>()
                val pairs = mutableListOf<Pair<String, String>>()
                domain?.details?.forEach { d ->
                    val key = when {
                        d.field == "name" -> "name"
                        d.field == "quantity" -> "quantity"
                        d.field.startsWith("customData.") -> d.field
                        d.field.startsWith("image_") -> d.field
                        else -> d.field
                    }
                    if (key !in map) {
                        map[key] = d.message
                        pairs += key to d.message
                    }
                }
                if (domain == null) {
                    AppLogger.error(AppLogger.newOpId(), "item.save", "INTERNAL_ERROR", e)
                }
                val general = when {
                    domain == null -> "Não foi possível salvar o item."
                    pairs.isEmpty() -> domain.message
                    else -> null
                }
                _state.value = _state.value.copy(isSaving = false)
                setErrors(map, pairs, general)
            }
        }
    }

    class Factory(
        private val container: AppContainer,
        private val savedStateHandle: SavedStateHandle,
        private val typeId: Int?,
        private val itemId: Int?,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ItemFormViewModel(container, savedStateHandle, typeId, itemId) as T
    }
}
