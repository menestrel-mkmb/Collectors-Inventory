package com.collector.inventory.domain.service

import com.collector.inventory.core.AppLogger
import com.collector.inventory.domain.error.DomainError
import com.collector.inventory.domain.error.ErrorCodes
import com.collector.inventory.domain.error.detail
import com.collector.inventory.domain.error.validationError
import com.collector.inventory.domain.filters.FilterSpec
import com.collector.inventory.domain.filters.ItemFilterSql
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.ImageView
import com.collector.inventory.domain.model.ItemListMeta
import com.collector.inventory.domain.model.ItemListResult
import com.collector.inventory.domain.model.ItemSummary
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.domain.repo.CollectionTypeRepository
import com.collector.inventory.domain.repo.ImageStore
import com.collector.inventory.domain.repo.ItemRepository
import com.collector.inventory.domain.repo.TransactionRunner
import com.collector.inventory.domain.validation.FieldValueValidator
import com.collector.inventory.domain.validation.ItemValuesBuilder
import com.collector.inventory.domain.validation.Limits
import com.collector.inventory.domain.validation.Normalization
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class ItemCreateInput(
    val collectionTypeId: Int,
    val name: String? = null,
    val quantity: Int? = null,
    val customData: JsonElement? = null,
    val images: Map<Int, String> = emptyMap(),
)

data class ItemUpdateInput(
    val collectionTypeId: Int? = null,
    val name: String? = null,
    val quantity: Int? = null,
    val customData: JsonElement? = null,
    val images: Map<Int, String> = emptyMap(),
)

data class DeleteItemResult(
    val deleted: Boolean = true,
    val deletedObjects: Int,
    val failedObjects: Int,
    val failedKeys: List<String> = emptyList(),
)

class ItemService(
    private val items: ItemRepository,
    private val types: CollectionTypeRepository,
    private val validator: FieldValueValidator,
    private val filters: ItemFilterSql = ItemFilterSql(),
    private val imageStore: ImageStore,
    private val tx: TransactionRunner,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private data class PreparedItem(
        val name: String,
        val quantity: Int,
        val customData: Map<String, JsonElement>,
    )

    private suspend fun requireType(id: Int) =
        types.getType(id) ?: throw DomainError(ErrorCodes.NOT_FOUND, "Tipo de coleção não encontrado.")

    suspend fun listItems(
        typeId: Int,
        q: String?,
        filterSpecs: List<FilterSpec>,
        page: Int,
        pageSize: Int = Limits.defaultPageSize,
    ): ItemListResult {
        requireType(typeId)
        if (page < 1) throw validationError("Valor fora do intervalo permitido.", listOf(detail("page", "OUT_OF_RANGE", "Valor mínimo: 1.")))
        if (pageSize < 1 || pageSize > Limits.maxPageSize) {
            throw validationError(
                "Valor fora do intervalo permitido.",
                listOf(detail("pageSize", "OUT_OF_RANGE", "Use entre 1 e ${Limits.maxPageSize}.")),
            )
        }
        val fields = types.listFields(typeId)
        val prepared = filters.build(typeId, fields, filterSpecs, q)
        val result = tx.run {
            val filtered = items.queryPage(prepared.whereSql, prepared.args, page, pageSize)
            val hydrated = if (filtered.ids.isEmpty()) emptyList() else items.getItemsByIds(filtered.ids)
            filtered to hydrated
        }
        val (filtered, hydrated) = result
        val meta = ItemListMeta(
            page = filtered.page,
            pageSize = pageSize,
            totalItems = filtered.totalItems,
            totalPages = filtered.totalPages,
            totalQuantity = filtered.totalQuantity,
        )
        return ItemListResult(hydrated, meta)
    }

    suspend fun getItem(id: Int): ItemSummary =
        items.getItem(id) ?: throw DomainError(ErrorCodes.NOT_FOUND, "Item não encontrado.")

    private suspend fun prepareData(
        fields: List<FieldDefinition>,
        nameRaw: String?,
        quantityRaw: Int?,
        customDataRaw: JsonElement?,
    ): PreparedItem {
        val errors = mutableListOf<com.collector.inventory.domain.error.ErrorDetail>()
        val nameField = fields.firstOrNull { it.systemKey == SystemKeys.NAME }
        var name = ""
        if (nameRaw == null || nameRaw.trim().isEmpty()) {
            val fallback = (nameField?.defaultValue as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            if (!fallback.isNullOrEmpty()) name = fallback
            else errors += detail("name", "REQUIRED", "Informe o nome do item.")
        } else {
            name = nameRaw.trim()
        }
        if (name.length > Limits.itemName) {
            errors += detail("name", "TOO_LONG", "O nome deve ter até ${Limits.itemName} caracteres.")
        }
        var quantity = 1
        if (quantityRaw != null) {
            if (quantityRaw < 1 || quantityRaw > Limits.maxInt) {
                errors += detail("quantity", "INVALID_QUANTITY", "Quantidade deve ser um número inteiro maior ou igual a 1.")
            } else {
                quantity = quantityRaw
            }
        }
        if (errors.isNotEmpty()) throw validationError("Dados inválidos.", errors)
        val normalized = validator.validateCustomData(fields, customDataRaw)
        return PreparedItem(name, quantity, normalized)
    }

    private fun validateUploadKeys(
        views: List<ImageView>,
        uploads: Map<Int, String>,
    ): MutableList<com.collector.inventory.domain.error.ErrorDetail> {
        val errors = mutableListOf<com.collector.inventory.domain.error.ErrorDetail>()
        if (uploads.size > Limits.maxViewsPerType) {
            throw validationError("Arquivos inválidos.", listOf(detail("images", "TOO_MANY_FILES", "Máximo de ${Limits.maxViewsPerType} arquivos por item.")))
        }
        val viewIds = views.map { it.id }.toSet()
        for (viewId in uploads.keys) {
            if (viewId !in viewIds) {
                errors += detail("image_$viewId", "UNKNOWN_IMAGE_VIEW", "Arquivo enviado para uma view que não pertence ao tipo.")
            }
        }
        return errors
    }

    suspend fun createItem(input: ItemCreateInput): ItemSummary {
        val type = requireType(input.collectionTypeId)
        val fields = types.listFields(type.id)
        val views = types.listViews(type.id)
        if (views.isEmpty()) throw DomainError(ErrorCodes.TYPE_WITHOUT_VIEWS, "O tipo precisa ter ao menos uma view de imagem.")
        val prepared = prepareData(fields, input.name, input.quantity, input.customData)
        val errors = validateUploadKeys(views, input.images)
        for (view in views) {
            val key = input.images[view.id]
            if (key.isNullOrBlank()) {
                errors += detail("image_${view.id}", "IMAGE_REQUIRED", "Envie uma imagem para a view \"${view.name}\".")
            } else if (imageStore.stagingFile(key) == null) {
                errors += detail("image_${view.id}", "IMAGE_REQUIRED", "Imagem temporária ausente para a view \"${view.name}\". Escolha novamente.")
            }
        }
        if (errors.isNotEmpty()) throw validationError("Imagens obrigatórias ausentes.", errors)
        val now = clock()
        val customJson = JsonObject(prepared.customData).toString()
        val copied = mutableListOf<String>()
        var itemId = 0
        try {
            tx.run {
                itemId = items.insertItem(
                    type.id, prepared.name, Normalization.search(prepared.name), prepared.quantity, customJson, now,
                )
                items.replaceItemValues(itemId, ItemValuesBuilder.build(fields, prepared.customData))
                items.replaceItemTags(itemId, ItemValuesBuilder.tagIdsFromCustomData(fields, prepared.customData))
                for (view in views) {
                    val stagedKey = input.images.getValue(view.id)
                    val finalKey = imageStore.copyToFinal(stagedKey, itemId, view.id)
                    copied += finalKey
                    val size = imageStore.stagingFile(stagedKey)?.length()?.toInt() ?: 0
                    items.upsertImage(itemId, view.id, finalKey, mimeFromKey(finalKey), size, now)
                }
            }
        } catch (e: Exception) {
            copied.forEach { imageStore.delete(it) }
            throw e
        }
        input.images.values.forEach { imageStore.deleteStaging(it) }
        return getItem(itemId)
    }

    suspend fun updateItem(id: Int, input: ItemUpdateInput): ItemSummary {
        val existing = items.getItem(id) ?: throw DomainError(ErrorCodes.NOT_FOUND, "Item não encontrado.")
        if (input.collectionTypeId != null && input.collectionTypeId != existing.item.collectionTypeId) {
            throw validationError("O tipo do item não pode ser alterado.", listOf(detail("collectionTypeId", "IMMUTABLE", "O tipo do item não pode ser alterado.")))
        }
        val typeId = existing.item.collectionTypeId
        requireType(typeId)
        val fields = types.listFields(typeId)
        val views = types.listViews(typeId)
        if (views.isEmpty()) throw DomainError(ErrorCodes.TYPE_WITHOUT_VIEWS, "O tipo precisa ter ao menos uma view de imagem.")
        val prepared = prepareData(fields, input.name, input.quantity, input.customData)
        val errors = validateUploadKeys(views, input.images)
        val existingByView = existing.images.associateBy { it.imageViewId }
        for (view in views) {
            val key = input.images[view.id]
            if (!key.isNullOrBlank()) {
                if (imageStore.stagingFile(key) == null) {
                    errors += detail("image_${view.id}", "IMAGE_REQUIRED", "Imagem temporária ausente para a view \"${view.name}\". Escolha novamente.")
                }
            } else {
                val existingImage = existingByView[view.id]
                if (existingImage == null || imageStore.resolve(existingImage.filePath) == null) {
                    errors += detail("image_${view.id}", "IMAGE_REQUIRED", "Envie uma imagem para a view \"${view.name}\".")
                }
            }
        }
        if (errors.isNotEmpty()) throw validationError("Imagens obrigatórias ausentes.", errors)
        val now = clock()
        val customJson = JsonObject(prepared.customData).toString()
        val copied = mutableListOf<String>()
        val oldKeys = mutableListOf<String>()
        try {
            tx.run {
                items.updateItem(id, prepared.name, Normalization.search(prepared.name), prepared.quantity, customJson, now)
                items.replaceItemValues(id, ItemValuesBuilder.build(fields, prepared.customData))
                items.replaceItemTags(id, ItemValuesBuilder.tagIdsFromCustomData(fields, prepared.customData))
                for (view in views) {
                    val stagedKey = input.images[view.id] ?: continue
                    val finalKey = imageStore.copyToFinal(stagedKey, id, view.id)
                    copied += finalKey
                    val old = existingByView[view.id]
                    if (old != null) oldKeys += old.filePath
                    val size = imageStore.stagingFile(stagedKey)?.length()?.toInt() ?: 0
                    items.upsertImage(id, view.id, finalKey, mimeFromKey(finalKey), size, now)
                }
            }
        } catch (e: Exception) {
            copied.forEach { imageStore.delete(it) }
            throw e
        }
        oldKeys.forEach { imageStore.delete(it) }
        input.images.values.forEach { imageStore.deleteStaging(it) }
        return getItem(id)
    }

    suspend fun deleteItem(id: Int): DeleteItemResult {
        val existing = items.getItem(id) ?: throw DomainError(ErrorCodes.NOT_FOUND, "Item não encontrado.")
        val keys = existing.images.map { it.filePath }
        tx.run { items.deleteItem(id) }
        var deleted = 0
        var failed = 0
        val failedKeys = mutableListOf<String>()
        for (key in keys) {
            val file = imageStore.resolve(key)
            if (file != null) {
                if (file.delete()) deleted++ else {
                    failed++
                    failedKeys += key
                }
            }
        }
        if (failed > 0) {
            AppLogger.event(AppLogger.newOpId(), "item.deleteFiles", "warn", itemId = id, count = failed.toLong())
        }
        return DeleteItemResult(true, deleted, failed, failedKeys)
    }

    private fun mimeFromKey(key: String): String = when {
        key.endsWith(".png") -> "image/png"
        key.endsWith(".webp") -> "image/webp"
        else -> "image/jpeg"
    }
}
