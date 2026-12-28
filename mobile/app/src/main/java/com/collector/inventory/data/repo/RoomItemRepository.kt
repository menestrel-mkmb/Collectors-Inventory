package com.collector.inventory.data.repo

import androidx.sqlite.db.SimpleSQLiteQuery
import com.collector.inventory.data.db.dao.ItemDao
import com.collector.inventory.data.db.entity.ItemEntity
import com.collector.inventory.data.db.entity.ItemImageEntity
import com.collector.inventory.data.db.entity.ItemTagEntity
import com.collector.inventory.data.db.entity.ItemValueEntity
import com.collector.inventory.domain.model.Item
import com.collector.inventory.domain.model.ItemImage
import com.collector.inventory.domain.model.ItemSummary
import com.collector.inventory.domain.model.Tag
import com.collector.inventory.domain.repo.FilteredPage
import com.collector.inventory.domain.repo.ItemRepository
import com.collector.inventory.domain.repo.ItemValueRow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

class RoomItemRepository(
    private val dao: ItemDao,
) : ItemRepository {
    private val json = Json { ignoreUnknownKeys = true }

    private fun ItemEntity.toDomain(): Item {
        val data = runCatching { json.parseToJsonElement(customData).jsonObject }.getOrDefault(JsonObject(emptyMap()))
        return Item(id, collectionTypeId, name, quantity, data, createdAt, updatedAt)
    }

    override suspend fun queryPage(filterSql: String, args: List<Any>, page: Int, pageSize: Int): FilteredPage {
        val totals = dao.rawTotals(SimpleSQLiteQuery("SELECT COUNT(*) AS total_items, COALESCE(SUM(quantity), 0) AS total_quantity FROM items WHERE $filterSql", args.toTypedArray()))
            ?: com.collector.inventory.data.db.dao.TotalsRow(0, 0)
        val totalItems = totals.totalItems
        val totalPages = max(1, ceil(totalItems.toDouble() / pageSize).toInt())
        val safePage = page.coerceIn(1, totalPages)
        if (totalItems == 0L) {
            return FilteredPage(emptyList(), totalItems, totals.totalQuantity, safePage, totalPages)
        }
        val offset = (safePage - 1) * pageSize
        val pageArgs = args + listOf<Any>(pageSize, offset)
        val ids = dao.rawPageIds(
            SimpleSQLiteQuery(
                "SELECT id FROM items WHERE $filterSql ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?",
                pageArgs.toTypedArray(),
            )
        ).map { it.id }
        return FilteredPage(ids, totalItems, totals.totalQuantity, safePage, totalPages)
    }

    override suspend fun getItem(id: Int): ItemSummary? = getItemsByIds(listOf(id)).firstOrNull()

    override suspend fun getItemsByIds(ids: List<Int>): List<ItemSummary> {
        if (ids.isEmpty()) return emptyList()
        val items = dao.getItemsByIds(ids).associateBy { it.id }
        val images = dao.listImagesForItems(ids).groupBy { it.image.itemId }
        val tags = dao.listTagsForItems(ids).groupBy { it.itemId }
        return ids.mapNotNull { id ->
            val entity = items[id] ?: return@mapNotNull null
            val itemImages = images[id].orEmpty().map {
                ItemImage(
                    id = it.image.id,
                    itemId = it.image.itemId,
                    imageViewId = it.image.imageViewId,
                    filePath = it.image.filePath,
                    mimeType = it.image.mimeType,
                    sizeBytes = it.image.sizeBytes,
                    createdAt = it.image.createdAt,
                    imageViewName = it.imageViewName,
                    viewPosition = it.viewPosition,
                )
            }
            val itemTags = tags[id].orEmpty().map { Tag(it.id, it.name, it.createdAt) }
            ItemSummary(
                item = entity.toDomain(),
                images = itemImages,
                tags = itemTags,
                thumbnailKey = itemImages.firstOrNull()?.filePath,
            )
        }
    }

    override suspend fun getRawItem(id: Int): Item? = dao.getRawItem(id)?.toDomain()

    override suspend fun insertItem(
        collectionTypeId: Int, name: String, nameSearch: String, quantity: Int,
        customDataJson: String, now: Long,
    ): Int = dao.insertItem(
        ItemEntity(
            collectionTypeId = collectionTypeId,
            name = name,
            nameSearch = nameSearch,
            quantity = quantity,
            customData = customDataJson,
            createdAt = now,
            updatedAt = now,
        )
    ).toInt()

    override suspend fun updateItem(
        id: Int, name: String, nameSearch: String, quantity: Int, customDataJson: String, now: Long,
    ) {
        val existing = dao.getRawItem(id) ?: return
        dao.updateItem(
            existing.copy(
                name = name,
                nameSearch = nameSearch,
                quantity = quantity,
                customData = customDataJson,
                updatedAt = now,
            )
        )
    }

    override suspend fun deleteItem(id: Int) = dao.deleteItem(id)

    override suspend fun touchItem(id: Int, now: Long) = dao.touchItem(id, now)

    override suspend fun listImagesForItem(itemId: Int): List<ItemImage> =
        dao.listImagesForItem(itemId).map {
            ItemImage(
                id = it.image.id,
                itemId = it.image.itemId,
                imageViewId = it.image.imageViewId,
                filePath = it.image.filePath,
                mimeType = it.image.mimeType,
                sizeBytes = it.image.sizeBytes,
                createdAt = it.image.createdAt,
                imageViewName = it.imageViewName,
                viewPosition = it.viewPosition,
            )
        }

    override suspend fun getImageForView(itemId: Int, viewId: Int): ItemImage? =
        dao.getImageForView(itemId, viewId)?.let {
            ItemImage(it.id, it.itemId, it.imageViewId, it.filePath, it.mimeType, it.sizeBytes, it.createdAt)
        }

    override suspend fun upsertImage(
        itemId: Int, viewId: Int, filePath: String, mimeType: String, sizeBytes: Int, now: Long,
    ) {
        val existing = dao.getImageForView(itemId, viewId)
        if (existing != null) {
            dao.updateImage(existing.copy(filePath = filePath, mimeType = mimeType, sizeBytes = sizeBytes))
        } else {
            dao.insertImage(
                ItemImageEntity(
                    itemId = itemId,
                    imageViewId = viewId,
                    filePath = filePath,
                    mimeType = mimeType,
                    sizeBytes = sizeBytes,
                    createdAt = now,
                )
            )
        }
    }

    override suspend fun deleteImage(itemId: Int, viewId: Int) = dao.deleteImage(itemId, viewId)

    override suspend fun replaceItemValues(itemId: Int, values: List<ItemValueRow>) {
        dao.deleteItemValues(itemId)
        if (values.isNotEmpty()) {
            dao.insertItemValues(
                values.map {
                    ItemValueEntity(
                        itemId = itemId,
                        fieldId = it.fieldId,
                        valueText = it.valueText,
                        valueSearch = it.valueSearch,
                        valueNum = it.valueNum,
                    )
                }
            )
        }
    }

    override suspend fun replaceItemTags(itemId: Int, tagIds: Set<Int>) {
        dao.deleteItemTags(itemId)
        if (tagIds.isNotEmpty()) {
            dao.insertItemTags(tagIds.sorted().map { ItemTagEntity(itemId, it) })
        }
    }

    override suspend fun getImageKeysForItem(itemId: Int): List<String> =
        dao.listImagesForItem(itemId).map { it.image.filePath }

    override suspend fun deleteItemsForType(typeId: Int): Int {
        val count = dao.listItemIdsForType(typeId).size
        dao.deleteItemsByType(typeId)
        return count
    }

    override suspend fun getMissingImageRows(itemIds: List<Int>): List<Pair<Int, String>> = emptyList()

    override suspend fun getImageKeysByItems(itemIds: List<Int>): Map<Int, List<String>> {
        if (itemIds.isEmpty()) return emptyMap()
        return dao.listImagesForItems(itemIds).groupBy({ it.image.itemId }, { it.image.filePath })
    }
}

class RoomTagRepository(
    private val dao: com.collector.inventory.data.db.dao.TagDao,
) : com.collector.inventory.domain.repo.TagRepository {
    private val json = Json { ignoreUnknownKeys = true }

    private fun com.collector.inventory.data.db.entity.TagEntity.toDomain() =
        Tag(id, name, createdAt)

    override suspend fun list(q: String?): List<Tag> {
        val normalized = q?.trim()?.takeIf { it.isNotEmpty() }?.let {
            com.collector.inventory.domain.validation.Normalization.search(it)
        }
        return dao.list(normalized).map { it.toDomain() }
    }

    override suspend fun getById(id: Int): Tag? = dao.getById(id)?.toDomain()

    override suspend fun findByNameKey(nameKey: String): Tag? = dao.findByNameKey(nameKey)?.toDomain()

    override suspend fun insert(name: String, nameKey: String, now: Long): Int =
        dao.insert(
            com.collector.inventory.data.db.entity.TagEntity(
                name = name,
                nameKey = nameKey,
                createdAt = now,
            )
        ).toInt()

    override suspend fun existingIds(ids: Set<Int>): Set<Int> =
        if (ids.isEmpty()) emptySet() else dao.existingIds(ids.toList()).toSet()
}
