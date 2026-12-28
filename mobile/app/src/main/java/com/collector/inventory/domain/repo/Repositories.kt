package com.collector.inventory.domain.repo

import android.net.Uri
import com.collector.inventory.domain.model.CollectionType
import com.collector.inventory.domain.model.CollectionTypeDetail
import com.collector.inventory.domain.model.CollectionTypeSummary
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.ImageView
import com.collector.inventory.domain.model.Item
import com.collector.inventory.domain.model.ItemImage
import com.collector.inventory.domain.model.ItemListResult
import com.collector.inventory.domain.model.ItemSummary
import com.collector.inventory.domain.model.Tag
import kotlinx.coroutines.flow.Flow

interface TransactionRunner {
    suspend fun <T> run(block: suspend () -> T): T
}

interface CollectionTypeRepository {
    fun observeTypeSummaries(): Flow<List<CollectionTypeSummary>>
    suspend fun listTypeSummaries(): List<CollectionTypeSummary>
    suspend fun getType(id: Int): CollectionType?
    suspend fun insertType(name: String, nameKey: String, description: String?, now: Long): Int
    suspend fun updateType(id: Int, name: String, nameKey: String, description: String?, now: Long)
    suspend fun deleteType(id: Int)
    suspend fun findTypeByNameKey(nameKey: String, excludeId: Int? = null): Int?
    suspend fun getTypeCounts(id: Int): Pair<Int, Long>
    suspend fun touchType(id: Int, now: Long)

    suspend fun listFields(typeId: Int): List<FieldDefinition>
    suspend fun getField(typeId: Int, fieldId: Int): FieldDefinition?
    suspend fun insertField(
        typeId: Int, name: String, nameKey: String, fieldType: FieldType, required: Boolean,
        optionsJson: String?, defaultValueJson: String?, position: Int, isSystem: Boolean,
        systemKey: String?, now: Long,
    ): Int
    suspend fun updateField(field: FieldDefinition, optionsJson: String?, defaultValueJson: String?, now: Long)
    suspend fun deleteField(fieldId: Int)
    suspend fun updateFieldPosition(fieldId: Int, position: Int, now: Long)
    suspend fun countFields(typeId: Int): Int
    suspend fun maxFieldPosition(typeId: Int): Int?
    suspend fun countFieldUsage(fieldId: Int): Int
    suspend fun fieldUsageMap(typeId: Int): Map<Int, Int>
    suspend fun countItemsUsingOptions(typeId: Int, fieldId: Int, optionIds: List<String>): Int
    suspend fun removeFieldKeyFromCustomData(typeId: Int, fieldId: Int, now: Long): Int
    suspend fun findFieldByNameKey(typeId: Int, nameKey: String, excludeId: Int? = null): Int?

    suspend fun listViews(typeId: Int): List<ImageView>
    suspend fun getView(typeId: Int, viewId: Int): ImageView?
    suspend fun insertView(typeId: Int, name: String, nameKey: String, position: Int, now: Long): Int
    suspend fun updateView(view: ImageView, name: String, nameKey: String, position: Int)
    suspend fun deleteView(viewId: Int)
    suspend fun countViews(typeId: Int): Int
    suspend fun maxViewPosition(typeId: Int): Int?
    suspend fun countImagesForView(viewId: Int): Int
    suspend fun findViewByNameKey(typeId: Int, nameKey: String, excludeId: Int? = null): Int?

    suspend fun listFileKeysForType(typeId: Int): List<String>
    suspend fun listStoredImageKeys(): List<String>
    suspend fun deleteItemsForType(typeId: Int): Int
    suspend fun rebuildItemTagsForType(typeId: Int)
}

interface ItemRepository {
    suspend fun queryPage(filterSql: String, args: List<Any>, page: Int, pageSize: Int): FilteredPage
    suspend fun getItem(id: Int): ItemSummary?
    suspend fun getRawItem(id: Int): Item?
    suspend fun insertItem(collectionTypeId: Int, name: String, nameSearch: String, quantity: Int, customDataJson: String, now: Long): Int
    suspend fun updateItem(id: Int, name: String, nameSearch: String, quantity: Int, customDataJson: String, now: Long)
    suspend fun deleteItem(id: Int)
    suspend fun touchItem(id: Int, now: Long)
    suspend fun listImagesForItem(itemId: Int): List<ItemImage>
    suspend fun getImageForView(itemId: Int, viewId: Int): ItemImage?
    suspend fun upsertImage(itemId: Int, viewId: Int, filePath: String, mimeType: String, sizeBytes: Int, now: Long)
    suspend fun deleteImage(itemId: Int, viewId: Int)
    suspend fun replaceItemValues(itemId: Int, values: List<ItemValueRow>)
    suspend fun replaceItemTags(itemId: Int, tagIds: Set<Int>)
    suspend fun getItemsByIds(ids: List<Int>): List<ItemSummary>
    suspend fun getImageKeysForItem(itemId: Int): List<String>
    suspend fun deleteItemsForType(typeId: Int): Int
    suspend fun getMissingImageRows(itemIds: List<Int>): List<Pair<Int, String>>
    suspend fun getImageKeysByItems(itemIds: List<Int>): Map<Int, List<String>>
}

data class FilteredPage(
    val ids: List<Int>,
    val totalItems: Long,
    val totalQuantity: Long,
    val page: Int,
    val totalPages: Int,
)

data class ItemValueRow(
    val fieldId: Int,
    val valueText: String? = null,
    val valueSearch: String? = null,
    val valueNum: Long? = null,
)

interface TagRepository {
    suspend fun list(q: String?): List<Tag>
    suspend fun getById(id: Int): Tag?
    suspend fun findByNameKey(nameKey: String): Tag?
    suspend fun insert(name: String, nameKey: String, now: Long): Int
    suspend fun existingIds(ids: Set<Int>): Set<Int>
}

data class StagedImage(
    val key: String,
    val mimeType: String,
    val extension: String,
    val sizeBytes: Int,
)

data class SweepResult(
    val stagingRemoved: Int = 0,
    val draftsRemoved: Int = 0,
    val orphansQuarantined: Int = 0,
    val quarantineRemoved: Int = 0,
    val missingFiles: Int = 0,
    val durationMs: Long = 0,
)

interface ImageStore {
    suspend fun stage(uri: Uri): StagedImage
    suspend fun copyToFinal(stagingKey: String, itemId: Int, viewId: Int): String
    fun resolve(key: String): java.io.File?
    fun delete(key: String)
    fun deleteStaging(key: String)
    fun stagingFile(key: String): java.io.File?
    suspend fun sweep(now: Long, activeStagingKeys: Set<String>, dbFinalKeys: Set<String>): SweepResult
}

interface DraftStore {
    suspend fun save(id: String, content: String)
    suspend fun load(id: String): String?
    suspend fun delete(id: String)
    suspend fun list(): List<Pair<String, String>>
    suspend fun deleteOlderThan(cutoff: Long): Int
}
