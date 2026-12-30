package com.collector.inventory.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.collector.inventory.AppContainer
import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.model.CollectionTypeDetail
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.ImageView
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.domain.model.Tag
import com.collector.inventory.domain.service.FieldCreateInput
import com.collector.inventory.domain.service.FieldUpdateInput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.collector.inventory.ui.dataCall

data class TypeEditorUiState(
    val loading: Boolean = true,
    val loadError: String? = null,
    val detail: CollectionTypeDetail? = null,
    val tab: Int = 0,
    val savingType: Boolean = false,
    val typeError: String? = null,
    val typeErrors: Map<String, String> = emptyMap(),
    val savingField: Boolean = false,
    val fieldErrors: Map<String, String> = emptyMap(),
    val fieldGeneralError: String? = null,
    val expandedFieldKey: Int? = null, // null = none, -1 = new field, >0 = field id
    val savingView: Boolean = false,
    val viewErrors: Map<String, String> = emptyMap(),
    val confirmAddViewName: String? = null,
    val deleteFieldTarget: FieldDefinition? = null,
    val deleteFieldError: String? = null,
    val deleteViewTarget: ImageView? = null,
    val deleteTypeConfirm: Boolean = false,
    val forcedDeleteOpen: Boolean = false,
    val deleteTypeError: String? = null,
    val deletingType: Boolean = false,
    val deletedType: Boolean = false,
    val allTags: List<Tag> = emptyList(),
    val dirtyKeys: Set<String> = emptySet(),
    val snackbar: String? = null,
)

class TypeEditorViewModel(
    private val container: AppContainer,
    private val savedStateHandle: SavedStateHandle,
    private val typeId: Int,
) : ViewModel() {
    private val _state = MutableStateFlow(TypeEditorUiState())
    val state: StateFlow<TypeEditorUiState> = _state.asStateFlow()

    init {
        _state.value = _state.value.copy(tab = savedStateHandle.get<Int>("tab") ?: 0)
        load()
        viewModelScope.launch {
            dataCall { container.tagService.list(null) }.onSuccess { tags ->
                _state.value = _state.value.copy(allTags = tags)
            }
        }
    }

    private fun load() {
        viewModelScope.launch {
            dataCall { container.collectionTypeService.getTypeDetail(typeId) }
                .onSuccess { detail ->
                    _state.value = _state.value.copy(loading = false, loadError = null, detail = detail)
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(loading = false, loadError = (e as? DomainError)?.message ?: "Não foi possível carregar o tipo.")
                }
        }
    }

    fun retry() {
        _state.value = _state.value.copy(loading = true, loadError = null)
        load()
    }

    fun selectTab(tab: Int) {
        savedStateHandle["tab"] = tab
        _state.value = _state.value.copy(tab = tab)
    }

    fun setDirty(key: String, dirty: Boolean) {
        val current = _state.value.dirtyKeys
        val next = if (dirty) current + key else current - key
        if (next != current) _state.value = _state.value.copy(dirtyKeys = next)
    }

    fun clearDirty() { _state.value = _state.value.copy(dirtyKeys = emptySet()) }

    fun toggleFieldForm(key: Int?) {
        val current = _state.value.expandedFieldKey
        val next = if (current == key) null else key
        _state.value = _state.value.copy(expandedFieldKey = next, fieldErrors = emptyMap(), fieldGeneralError = null)
        setDirty("field", false)
    }

    fun closeFieldForm() {
        _state.value = _state.value.copy(expandedFieldKey = null, fieldErrors = emptyMap(), fieldGeneralError = null)
        setDirty("field", false)
    }

    fun saveField(fieldId: Int?, create: FieldCreateInput?, update: FieldUpdateInput?) {
        if (_state.value.savingField) return
        _state.value = _state.value.copy(savingField = true, fieldErrors = emptyMap(), fieldGeneralError = null)
        viewModelScope.launch {
            dataCall {
                if (fieldId == null && create != null) {
                    container.collectionTypeService.createField(typeId, create)
                } else {
                    container.collectionTypeService.updateField(typeId, fieldId!!, update!!)
                }
            }.onSuccess {
                _state.value = _state.value.copy(savingField = false, expandedFieldKey = null, snackbar = "Campo salvo.")
                setDirty("field", false)
                load()
            }.onFailure { e ->
                val domain = e as? DomainError
                val errors = mutableMapOf<String, String>()
                domain?.details?.forEach { d ->
                    val key = when {
                        d.field.startsWith("options") -> "options"
                        d.field.startsWith("defaultValue") -> "defaultValue"
                        else -> d.field
                    }
                    errors.putIfAbsent(key, d.message)
                }
                _state.value = _state.value.copy(
                    savingField = false,
                    fieldErrors = errors,
                    fieldGeneralError = if (errors.isEmpty()) domain?.message ?: "Não foi possível salvar o campo." else domain?.message,
                )
            }
        }
    }

    fun requestDeleteField(field: FieldDefinition) {
        _state.value = _state.value.copy(deleteFieldTarget = field, deleteFieldError = null)
    }

    fun dismissDeleteField() {
        _state.value = _state.value.copy(deleteFieldTarget = null, deleteFieldError = null)
    }

    fun confirmDeleteField() {
        val field = _state.value.deleteFieldTarget ?: return
        viewModelScope.launch {
            dataCall { container.collectionTypeService.deleteField(typeId, field.id) }
                .onSuccess {
                    _state.value = _state.value.copy(deleteFieldTarget = null, deleteFieldError = null, snackbar = "Campo excluído.")
                    load()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(deleteFieldTarget = null, deleteFieldError = (e as? DomainError)?.message ?: "Não foi possível excluir o campo.", snackbar = (e as? DomainError)?.message ?: "Não foi possível excluir o campo.")
                }
        }
    }

    fun moveField(field: FieldDefinition, direction: Int) {
        val fields = _state.value.detail?.fields ?: return
        val index = fields.indexOfFirst { it.id == field.id }
        val targetIndex = index + direction
        if (index < 0 || targetIndex !in fields.indices) return
        val other = fields[targetIndex]
        viewModelScope.launch {
            dataCall { container.collectionTypeService.reorderFields(typeId, field.id, other.id) }
                .onSuccess {
                    _state.value = _state.value.copy(snackbar = "Campo movido para posição ${targetIndex + 1} de ${fields.size}.")
                    load()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(snackbar = (e as? DomainError)?.message ?: "Não foi possível reordenar; recarregando.")
                    load()
                }
        }
    }

    fun requestAddView(name: String) {
        val detail = _state.value.detail ?: return
        if (_state.value.savingView) return
        if (detail.itemCount > 0) {
            _state.value = _state.value.copy(confirmAddViewName = name, viewErrors = emptyMap())
        } else {
            addView(name)
        }
    }

    fun dismissConfirmAddView() {
        _state.value = _state.value.copy(confirmAddViewName = null)
    }

    fun confirmAddView() {
        val name = _state.value.confirmAddViewName ?: return
        _state.value = _state.value.copy(confirmAddViewName = null)
        addView(name)
    }

    private fun addView(name: String) {
        _state.value = _state.value.copy(savingView = true, viewErrors = emptyMap())
        viewModelScope.launch {
            dataCall { container.collectionTypeService.createView(typeId, name) }
                .onSuccess {
                    _state.value = _state.value.copy(savingView = false, viewErrors = emptyMap(), snackbar = "View adicionada.")
                    load()
                }
                .onFailure { e ->
                    val errors = (e as? DomainError)?.details?.associate { it.field to it.message }.orEmpty()
                    _state.value = _state.value.copy(
                        savingView = false,
                        viewErrors = if (errors.isEmpty()) mapOf("_general" to ((e as? DomainError)?.message ?: "Não foi possível adicionar a view.")) else errors,
                    )
                }
        }
    }

    fun renameView(view: ImageView, name: String) {
        if (_state.value.savingView) return
        _state.value = _state.value.copy(savingView = true, viewErrors = emptyMap())
        viewModelScope.launch {
            dataCall { container.collectionTypeService.updateView(typeId, view.id, name = name) }
                .onSuccess {
                    _state.value = _state.value.copy(savingView = false, snackbar = "View salva.")
                    setDirty("view_${view.id}", false)
                    load()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        savingView = false,
                        viewErrors = mapOf("view_${view.id}" to ((e as? DomainError)?.message ?: "Não foi possível salvar a view.")),
                    )
                }
        }
    }

    fun requestDeleteView(view: ImageView) {
        _state.value = _state.value.copy(deleteViewTarget = view)
    }

    fun dismissDeleteView() { _state.value = _state.value.copy(deleteViewTarget = null) }

    fun confirmDeleteView() {
        val view = _state.value.deleteViewTarget ?: return
        viewModelScope.launch {
            dataCall { container.collectionTypeService.deleteView(typeId, view.id) }
                .onSuccess {
                    _state.value = _state.value.copy(deleteViewTarget = null, snackbar = "View excluída.")
                    load()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        deleteViewTarget = null,
                        snackbar = (e as? DomainError)?.message ?: "Não foi possível excluir a view.",
                    )
                }
        }
    }

    fun moveView(view: ImageView, direction: Int) {
        val views = _state.value.detail?.views ?: return
        val index = views.indexOfFirst { it.id == view.id }
        val targetIndex = index + direction
        if (index < 0 || targetIndex !in views.indices) return
        val other = views[targetIndex]
        viewModelScope.launch {
            dataCall { container.collectionTypeService.reorderViews(typeId, view.id, other.id) }
                .onSuccess {
                    _state.value = _state.value.copy(snackbar = "View movida para posição ${targetIndex + 1} de ${views.size}.")
                    load()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(snackbar = (e as? DomainError)?.message ?: "Não foi possível reordenar; recarregando.")
                    load()
                }
        }
    }

    fun saveTypeData(name: String, description: String) {
        if (_state.value.savingType) return
        _state.value = _state.value.copy(savingType = true, typeErrors = emptyMap(), typeError = null)
        viewModelScope.launch {
            dataCall { container.collectionTypeService.updateType(typeId, name, description, updateDescription = true) }
                .onSuccess {
                    _state.value = _state.value.copy(savingType = false, snackbar = "Dados do tipo salvos.")
                    setDirty("type", false)
                    load()
                }
                .onFailure { e ->
                    val domain = e as? DomainError
                    _state.value = _state.value.copy(
                        savingType = false,
                        typeError = domain?.message ?: "Não foi possível salvar os dados.",
                        typeErrors = domain?.details?.associate { it.field to it.message }.orEmpty(),
                    )
                }
        }
    }

    fun requestSimpleDeleteType() { _state.value = _state.value.copy(deleteTypeConfirm = true, deleteTypeError = null) }
    fun dismissSimpleDeleteType() { _state.value = _state.value.copy(deleteTypeConfirm = false) }
    fun openForcedDelete() { _state.value = _state.value.copy(forcedDeleteOpen = true, deleteTypeError = null) }
    fun dismissForcedDelete() { _state.value = _state.value.copy(forcedDeleteOpen = false, deleteTypeError = null) }

    fun deleteType(force: Boolean) {
        if (_state.value.deletingType) return
        _state.value = _state.value.copy(deletingType = true, deleteTypeError = null)
        viewModelScope.launch {
            dataCall { container.collectionTypeService.deleteType(typeId, force) }
                .onSuccess {
                    if (container.lastTypeId() == typeId) container.setLastTypeId(null)
                    _state.value = _state.value.copy(deletingType = false, deletedType = true, deleteTypeConfirm = false, forcedDeleteOpen = false)
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        deletingType = false,
                        deleteTypeError = (e as? DomainError)?.message ?: "Não foi possível excluir o tipo.",
                    )
                }
        }
    }

    fun clearSnackbar() { _state.value = _state.value.copy(snackbar = null) }

    class Factory(
        private val container: AppContainer,
        private val savedStateHandle: SavedStateHandle,
        private val typeId: Int,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            TypeEditorViewModel(container, savedStateHandle, typeId) as T
    }
}
