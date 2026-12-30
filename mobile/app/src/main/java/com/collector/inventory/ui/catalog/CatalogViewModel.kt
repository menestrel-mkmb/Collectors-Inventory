package com.collector.inventory.ui.catalog

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.collector.inventory.AppContainer
import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.filters.FilterSpec
import com.collector.inventory.domain.model.CollectionTypeDetail
import com.collector.inventory.domain.model.CollectionTypeSummary
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.ItemSummary
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.domain.model.Tag
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import com.collector.inventory.ui.dataCall

data class CatalogUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
    val detail: CollectionTypeDetail? = null,
    val types: List<CollectionTypeSummary> = emptyList(),
    val queryInput: String = "",
    val appliedQuery: String = "",
    val filters: List<FilterSpec> = emptyList(),
    val page: Int = 1,
    val items: List<ItemSummary> = emptyList(),
    val totalItems: Long = 0,
    val totalQuantity: Long = 0,
    val totalPages: Int = 1,
    val allTags: List<Tag> = emptyList(),
    val snackbar: String? = null,
    val deleteTarget: ItemSummary? = null,
    val deleting: Boolean = false,
    val showFilters: Boolean = false,
    val filterError: String? = null,
    val scrollResetToken: Int = 0,
    val refreshCountToken: Int = 0,
    val highlightItemId: Int? = null,
) {
    val fields: List<FieldDefinition> get() = detail?.fields.orEmpty()
    val views: List<com.collector.inventory.domain.model.ImageView> get() = detail?.views.orEmpty()
    val filterableFields: List<FieldDefinition>
        get() = fields.filter { it.systemKey != SystemKeys.NAME }
}

class CatalogViewModel(
    private val container: AppContainer,
    private val savedStateHandle: SavedStateHandle,
    private val typeId: Int,
) : ViewModel() {
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow(CatalogUiState())
    val state: StateFlow<CatalogUiState> = _state.asStateFlow()

    init {
        val restored = savedStateHandle.get<String>("filters_json")
        val filters = restored?.let {
            runCatching { json.decodeFromString(ListSerializer(FilterSpec.serializer()), it) }.getOrDefault(emptyList())
        }.orEmpty()
        _state.value = _state.value.copy(
            queryInput = savedStateHandle.get<String>("query_input") ?: "",
            appliedQuery = savedStateHandle.get<String>("applied_query") ?: "",
            filters = filters,
            page = savedStateHandle.get<Int>("page") ?: 1,
        )
        refreshAll()
    }

    private fun persist() {
        val s = _state.value
        savedStateHandle["query_input"] = s.queryInput
        savedStateHandle["applied_query"] = s.appliedQuery
        savedStateHandle["page"] = s.page
        savedStateHandle["filters_json"] = json.encodeToString(ListSerializer(FilterSpec.serializer()), s.filters)
    }

    fun refreshAll() {
        viewModelScope.launch {
            dataCall {
                val detail = container.collectionTypeService.getTypeDetail(typeId)
                val types = container.collectionTypeService.listTypeSummaries()
                val tags = container.tagService.list(null)
                Triple(detail, types, tags)
            }.onSuccess { (detail, types, tags) ->
                _state.value = _state.value.copy(detail = detail, types = types, allTags = tags, loading = false)
                loadItems(showSkeleton = false)
            }.onFailure { e ->
                _state.value = _state.value.copy(
                    loading = false,
                    refreshing = false,
                    error = if (e is DomainError && e.code == "NOT_FOUND") "Tipo de coleção não encontrado." else (e.message ?: "Não foi possível carregar o catálogo."),
                )
            }
        }
    }

    private fun loadItems(showSkeleton: Boolean = false) {
        val snapshot = _state.value
        if (showSkeleton) _state.value = snapshot.copy(loading = true, error = null)
        else _state.value = snapshot.copy(refreshing = true, error = null)
        viewModelScope.launch {
            dataCall {
                container.itemService.listItems(
                    typeId = typeId,
                    q = snapshot.appliedQuery.takeIf { it.isNotBlank() },
                    filterSpecs = snapshot.filters,
                    page = snapshot.page,
                    pageSize = PAGE_SIZE,
                )
            }.onSuccess { result ->
                _state.value = _state.value.copy(
                    loading = false,
                    refreshing = false,
                    error = null,
                    items = result.items,
                    totalItems = result.meta.totalItems,
                    totalQuantity = result.meta.totalQuantity,
                    totalPages = result.meta.totalPages,
                    page = result.meta.page,
                )
                persist()
            }.onFailure { e ->
                val domain = e as? DomainError
                if (domain?.code == "INVALID_FILTERS" && snapshot.filters.isNotEmpty()) {
                    _state.value = _state.value.copy(
                        filters = emptyList(),
                        page = 1,
                        scrollResetToken = _state.value.scrollResetToken + 1,
                        snackbar = "Filtros removidos: campo excluído.",
                        loading = false,
                        refreshing = false,
                    )
                    persist()
                    loadItems(showSkeleton = false)
                } else {
                    _state.value = _state.value.copy(
                        loading = false,
                        refreshing = false,
                        error = domain?.message ?: "Não foi possível carregar os itens.",
                    )
                }
            }
        }
    }

    fun retry() {
        if (_state.value.detail == null) {
            _state.value = _state.value.copy(loading = true, error = null)
            refreshAll()
        } else {
            loadItems(showSkeleton = _state.value.items.isEmpty())
        }
    }

    fun onQueryInputChange(text: String) {
        _state.value = _state.value.copy(queryInput = text)
        savedStateHandle["query_input"] = text
    }

    fun applySearch() {
        val query = _state.value.queryInput.trim()
        _state.value = _state.value.copy(
            appliedQuery = query,
            page = 1,
            scrollResetToken = _state.value.scrollResetToken + 1,
        )
        persist()
        loadItems()
    }

    fun clearSearch() {
        _state.value = _state.value.copy(
            queryInput = "",
            appliedQuery = "",
            page = 1,
            scrollResetToken = _state.value.scrollResetToken + 1,
        )
        persist()
        loadItems()
    }

    fun removeFilter(index: Int) {
        val current = _state.value.filters
        if (index !in current.indices) return
        _state.value = _state.value.copy(
            filters = current.toMutableList().also { it.removeAt(index) },
            page = 1,
            scrollResetToken = _state.value.scrollResetToken + 1,
        )
        persist()
        loadItems()
    }

    fun clearFilters() {
        if (_state.value.filters.isEmpty()) return
        _state.value = _state.value.copy(
            filters = emptyList(),
            page = 1,
            scrollResetToken = _state.value.scrollResetToken + 1,
        )
        persist()
        loadItems()
    }

    fun clearAllFilters() {
        _state.value = _state.value.copy(
            queryInput = "",
            appliedQuery = "",
            filters = emptyList(),
            page = 1,
            scrollResetToken = _state.value.scrollResetToken + 1,
        )
        persist()
        loadItems()
    }

    fun goToPage(page: Int) {
        val target = page.coerceIn(1, _state.value.totalPages.coerceAtLeast(1))
        if (target == _state.value.page) return
        _state.value = _state.value.copy(page = target, scrollResetToken = _state.value.scrollResetToken + 1)
        persist()
        loadItems()
    }

    fun openFilters() { _state.value = _state.value.copy(showFilters = true, filterError = null) }
    fun closeFilters() { _state.value = _state.value.copy(showFilters = false, filterError = null) }

    fun applyFilters(specs: List<FilterSpec>) {
        viewModelScope.launch {
            dataCall {
                container.itemService.listItems(
                    typeId = typeId,
                    q = _state.value.appliedQuery.takeIf { it.isNotBlank() },
                    filterSpecs = specs,
                    page = 1,
                    pageSize = PAGE_SIZE,
                )
            }.onSuccess { result ->
                _state.value = _state.value.copy(
                    filters = specs,
                    showFilters = false,
                    filterError = null,
                    page = result.meta.page,
                    items = result.items,
                    totalItems = result.meta.totalItems,
                    totalQuantity = result.meta.totalQuantity,
                    totalPages = result.meta.totalPages,
                    scrollResetToken = _state.value.scrollResetToken + 1,
                    refreshCountToken = _state.value.refreshCountToken + 1,
                )
                persist()
            }.onFailure { e ->
                val domain = e as? DomainError
                val detailMessage = domain?.details?.firstOrNull()?.let { "${it.field}: ${it.message}" }
                _state.value = _state.value.copy(
                    filterError = detailMessage ?: domain?.message ?: "Filtros inválidos.",
                    showFilters = true,
                )
            }
        }
    }

    fun requestDelete(item: ItemSummary) {
        _state.value = _state.value.copy(deleteTarget = item)
    }

    fun dismissDelete() {
        if (_state.value.deleting) return
        _state.value = _state.value.copy(deleteTarget = null)
    }

    fun confirmDelete() {
        val target = _state.value.deleteTarget ?: return
        if (_state.value.deleting) return
        _state.value = _state.value.copy(deleting = true)
        viewModelScope.launch {
            dataCall { container.itemService.deleteItem(target.item.id) }
                .onSuccess {
                    val currentPage = _state.value.page
                    _state.value = _state.value.copy(
                        deleting = false,
                        deleteTarget = null,
                        snackbar = "Item excluído.",
                        page = if (_state.value.items.size <= 1 && currentPage > 1) currentPage - 1 else currentPage,
                        scrollResetToken = _state.value.scrollResetToken + 1,
                    )
                    persist()
                    loadItems()
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        deleting = false,
                        deleteTarget = null,
                        snackbar = (e as? DomainError)?.message ?: "Não foi possível excluir o item.",
                    )
                }
        }
    }

    fun onExternalEvent(event: String) {
        when {
            event.startsWith("item_created:") -> {
                val id = event.substringAfter(':').toIntOrNull()
                _state.value = _state.value.copy(
                    queryInput = "",
                    appliedQuery = "",
                    filters = emptyList(),
                    page = 1,
                    scrollResetToken = _state.value.scrollResetToken + 1,
                    highlightItemId = id,
                    snackbar = "Item salvo.",
                )
                persist()
                loadItems()
            }
            event.startsWith("item_updated:") -> {
                val id = event.substringAfter(':').toIntOrNull()
                viewModelScope.launch {
                    val hayContexto = _state.value.appliedQuery.isNotBlank() || _state.value.filters.isNotEmpty()
                    dataCall {
                        container.itemService.listItems(
                            typeId = typeId,
                            q = _state.value.appliedQuery.takeIf { it.isNotBlank() },
                            filterSpecs = _state.value.filters,
                            page = _state.value.page,
                            pageSize = PAGE_SIZE,
                        )
                    }.onSuccess { result ->
                        val stillVisible = id == null || result.items.any { it.item.id == id }
                        _state.value = _state.value.copy(
                            items = result.items,
                            totalItems = result.meta.totalItems,
                            totalQuantity = result.meta.totalQuantity,
                            totalPages = result.meta.totalPages,
                            page = result.meta.page,
                            error = null,
                            highlightItemId = if (stillVisible) id else null,
                            snackbar = if (!stillVisible && hayContexto) "Item salvo; não corresponde aos filtros atuais." else "Item salvo.",
                        )
                        persist()
                    }.onFailure { e ->
                        _state.value = _state.value.copy(
                            snackbar = (e as? DomainError)?.message ?: "Item salvo; não foi possível atualizar a lista.",
                        )
                        loadItems()
                    }
                }
            }
            else -> loadItems()
        }
    }

    fun clearSnackbar() { _state.value = _state.value.copy(snackbar = null) }
    fun clearHighlight() { _state.value = _state.value.copy(highlightItemId = null) }

    class Factory(
        private val container: AppContainer,
        private val savedStateHandle: SavedStateHandle,
        private val typeId: Int,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CatalogViewModel(container, savedStateHandle, typeId) as T
    }

    companion object {
        const val PAGE_SIZE = 24
    }
}
