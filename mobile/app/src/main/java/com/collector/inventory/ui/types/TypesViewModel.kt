package com.collector.inventory.ui.types

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.collector.inventory.AppContainer
import com.collector.inventory.core.AppLogger
import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.model.CollectionTypeSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import com.collector.inventory.ui.dataCall

data class TypesUiState(
    val types: List<CollectionTypeSummary> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val createOpen: Boolean = false,
    val createSaving: Boolean = false,
    val createError: String? = null,
    val deleteTarget: CollectionTypeSummary? = null,
    val deleteSaving: Boolean = false,
    val deleteError: String? = null,
    val createdTypeId: Int? = null,
    val snackbar: String? = null,
)

class TypesViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(TypesUiState())
    val state: StateFlow<TypesUiState> = _state.asStateFlow()

    init {
        container.collectionTypeService.observeTypeSummaries()
            .onEach { summaries ->
                _state.value = _state.value.copy(types = summaries, loading = false, error = null)
            }
            .catch { e ->
                _state.value = _state.value.copy(loading = false, error = e.message ?: "Não foi possível carregar os tipos.")
            }
            .launchIn(viewModelScope)
    }

    fun retry() {
        _state.value = _state.value.copy(loading = true, error = null)
        viewModelScope.launch {
            dataCall { container.collectionTypeService.listTypeSummaries() }
                .onSuccess { _state.value = _state.value.copy(types = it, loading = false) }
                .onFailure { _state.value = _state.value.copy(loading = false, error = "Não foi possível carregar os tipos.") }
        }
    }

    fun openCreate() { _state.value = _state.value.copy(createOpen = true, createError = null) }
    fun closeCreate() { _state.value = _state.value.copy(createOpen = false, createError = null) }

    fun createType(name: String, description: String) {
        if (_state.value.createSaving) return
        _state.value = _state.value.copy(createSaving = true, createError = null)
        viewModelScope.launch {
            dataCall { container.collectionTypeService.createType(name, description) }
                .onSuccess { detail ->
                    _state.value = _state.value.copy(createSaving = false, createOpen = false, createdTypeId = detail.type.id)
                }
                .onFailure { e ->
                    val domain = e as? DomainError
                    AppLogger.error(
                        opId = AppLogger.newOpId(),
                        action = "type.create",
                        errorCode = domain?.code ?: "INTERNAL_ERROR",
                        throwable = e.takeIf { domain == null },
                    )
                    _state.value = _state.value.copy(
                        createSaving = false,
                        createError = domain?.message ?: "Não foi possível criar o tipo.",
                    )
                }
        }
    }

    fun consumeCreated() { _state.value = _state.value.copy(createdTypeId = null) }

    fun requestDelete(type: CollectionTypeSummary) {
        _state.value = _state.value.copy(deleteTarget = type, deleteError = null)
    }

    fun dismissDelete() {
        _state.value = _state.value.copy(deleteTarget = null, deleteError = null, deleteSaving = false)
    }

    fun confirmDelete() {
        val target = _state.value.deleteTarget ?: return
        if (_state.value.deleteSaving) return
        _state.value = _state.value.copy(deleteSaving = true, deleteError = null)
        viewModelScope.launch {
            dataCall { container.collectionTypeService.deleteType(target.type.id, force = false) }
                .onSuccess {
                    if (container.lastTypeId() == target.type.id) container.setLastTypeId(null)
                    _state.value = _state.value.copy(deleteSaving = false, deleteTarget = null, snackbar = "Tipo excluído.")
                }
                .onFailure { e ->
                    val domain = e as? DomainError
                    _state.value = _state.value.copy(
                        deleteSaving = false,
                        deleteTarget = if (domain?.code == "COLLECTION_TYPE_HAS_ITEMS") _state.value.deleteTarget else null,
                        deleteError = domain?.message ?: "Não foi possível excluir o tipo.",
                    )
                }
        }
    }

    fun clearSnackbar() { _state.value = _state.value.copy(snackbar = null) }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = TypesViewModel(container) as T
    }
}
