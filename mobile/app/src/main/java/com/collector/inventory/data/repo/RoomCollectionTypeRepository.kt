package com.collector.inventory.data.repo

import com.collector.inventory.data.db.dao.CollectionTypeDao
import com.collector.inventory.data.db.entity.CollectionImageViewEntity
import com.collector.inventory.data.db.entity.CollectionTypeEntity
import com.collector.inventory.data.db.entity.FieldDefinitionEntity
import com.collector.inventory.domain.model.CollectionType
import com.collector.inventory.domain.model.CollectionTypeSummary
import com.collector.inventory.domain.model.FieldDefinition
import com.collector.inventory.domain.model.FieldType
import com.collector.inventory.domain.model.ImageView
import com.collector.inventory.domain.model.SelectOption
import com.collector.inventory.domain.model.SystemKeys
import com.collector.inventory.domain.repo.CollectionTypeRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

class RoomCollectionTypeRepository(
    private val dao: CollectionTypeDao,
) : CollectionTypeRepository {
    private val json = Json { ignoreUnknownKeys = true }

    private fun CollectionTypeEntity.toDomain() = CollectionType(id, name, description, createdAt, updatedAt)

    private fun FieldDefinitionEntity.toDomain(usageCount: Int = 0): FieldDefinition {
        val fieldType = FieldType.fromWire(fieldType) ?: FieldType.TEXT
        val options = options?.let {
            runCatching { json.decodeFromString(ListSerializer(SelectOption.serializer()), it) }.getOrNull()
        }
        val defaultValue = defaultValue?.let { runCatching { json.parseToJsonElement(it) }.getOrNull() }
        return FieldDefinition(
            id = id,
            collectionTypeId = collectionTypeId,
            name = name,
            fieldType = fieldType,
            required = required,
            options = options,
            defaultValue = defaultValue,
            position = position,
            isSystem = isSystem,
            systemKey = systemKey,
            createdAt = createdAt,
            updatedAt = updatedAt,
            usageCount = usageCount,
        )
    }

    override fun observeTypeSummaries(): Flow<List<CollectionTypeSummary>> =
        dao.observeTypeSummaries().map { rows ->
            rows.map {
                CollectionTypeSummary(
                    type = it.type.toDomain(),
                    itemCount = it.itemCount,
                    totalQuantity = it.totalQuantity,
                    fieldCount = it.fieldCount,
                    imageViewCount = it.imageViewCount,
                )
            }
        }

    override suspend fun listTypeSummaries(): List<CollectionTypeSummary> =
        dao.listTypeSummaries().map {
            CollectionTypeSummary(
                type = it.type.toDomain(),
                itemCount = it.itemCount,
                totalQuantity = it.totalQuantity,
                fieldCount = it.fieldCount,
                imageViewCount = it.imageViewCount,
            )
        }

    override suspend fun getType(id: Int): CollectionType? = dao.getType(id)?.toDomain()

    override suspend fun insertType(name: String, nameKey: String, description: String?, now: Long): Int =
        dao.insertType(
            CollectionTypeEntity(
                name = name,
                nameKey = nameKey,
                description = description,
                createdAt = now,
                updatedAt = now,
            )
        ).toInt()

    override suspend fun updateType(id: Int, name: String, nameKey: String, description: String?, now: Long) {
        val existing = dao.getType(id) ?: return
        dao.updateType(
            existing.copy(
                name = name,
                nameKey = nameKey,
                description = description,
                updatedAt = now,
            )
        )
    }

    override suspend fun deleteType(id: Int) = dao.deleteType(id)

    override suspend fun findTypeByNameKey(nameKey: String, excludeId: Int?): Int? =
        dao.findTypeByNameKey(nameKey, excludeId)

    override suspend fun getTypeCounts(id: Int): Pair<Int, Long> {
        val row = dao.getTypeCounts(id)
        return row.itemCount to row.totalQuantity
    }

    override suspend fun touchType(id: Int, now: Long) = dao.touchType(id, now)

    override suspend fun listFields(typeId: Int): List<FieldDefinition> {
        val fields = dao.listFields(typeId)
        val usage = dao.fieldUsageMap(typeId).associate { it.fieldId to it.usageCount }
        val itemCount = dao.getTypeCounts(typeId).itemCount
        return fields.map { entity ->
            val count = if (entity.systemKey == SystemKeys.NAME) itemCount else usage[entity.id] ?: 0
            entity.toDomain(count)
        }
    }

    override suspend fun getField(typeId: Int, fieldId: Int): FieldDefinition? =
        dao.getField(typeId, fieldId)?.toDomain()

    override suspend fun insertField(
        typeId: Int, name: String, nameKey: String, fieldType: FieldType, required: Boolean,
        optionsJson: String?, defaultValueJson: String?, position: Int, isSystem: Boolean,
        systemKey: String?, now: Long,
    ): Int = dao.insertField(
        FieldDefinitionEntity(
            collectionTypeId = typeId,
            name = name,
            nameKey = nameKey,
            fieldType = fieldType.wire,
            required = required,
            options = optionsJson,
            defaultValue = defaultValueJson,
            position = position,
            isSystem = isSystem,
            systemKey = systemKey,
            createdAt = now,
            updatedAt = now,
        )
    ).toInt()

    override suspend fun updateField(field: FieldDefinition, optionsJson: String?, defaultValueJson: String?, now: Long) {
        dao.updateField(
            FieldDefinitionEntity(
                id = field.id,
                collectionTypeId = field.collectionTypeId,
                name = field.name,
                nameKey = com.collector.inventory.domain.validation.Normalization.key(field.name),
                fieldType = field.fieldType.wire,
                required = field.required,
                options = optionsJson,
                defaultValue = defaultValueJson,
                position = field.position,
                isSystem = field.isSystem,
                systemKey = field.systemKey,
                createdAt = field.createdAt,
                updatedAt = now,
            )
        )
    }

    override suspend fun deleteField(fieldId: Int) = dao.deleteField(fieldId)

    override suspend fun updateFieldPosition(fieldId: Int, position: Int, now: Long) =
        dao.updateFieldPosition(fieldId, position, now)

    override suspend fun countFields(typeId: Int): Int = dao.countFields(typeId)

    override suspend fun maxFieldPosition(typeId: Int): Int? = dao.maxFieldPosition(typeId)

    override suspend fun countFieldUsage(fieldId: Int): Int = dao.countFieldUsage(fieldId)

    override suspend fun fieldUsageMap(typeId: Int): Map<Int, Int> =
        dao.fieldUsageMap(typeId).associate { it.fieldId to it.usageCount }

    override suspend fun countItemsUsingOptions(typeId: Int, fieldId: Int, optionIds: List<String>): Int =
        if (optionIds.isEmpty()) 0 else dao.countItemsUsingOptions(fieldId, optionIds)

    override suspend fun removeFieldKeyFromCustomData(typeId: Int, fieldId: Int, now: Long): Int =
        dao.removeFieldKeyFromCustomData(typeId, fieldId, now)

    override suspend fun findFieldByNameKey(typeId: Int, nameKey: String, excludeId: Int?): Int? =
        dao.findFieldByNameKey(typeId, nameKey, excludeId)

    override suspend fun listViews(typeId: Int): List<ImageView> =
        dao.listViews(typeId).map {
            ImageView(
                id = it.view.id,
                collectionTypeId = it.view.collectionTypeId,
                name = it.view.name,
                position = it.view.position,
                createdAt = it.view.createdAt,
                usageCount = it.usageCount,
            )
        }

    override suspend fun getView(typeId: Int, viewId: Int): ImageView? =
        dao.getView(typeId, viewId)?.let {
            ImageView(it.id, it.collectionTypeId, it.name, it.position, it.createdAt)
        }

    override suspend fun insertView(typeId: Int, name: String, nameKey: String, position: Int, now: Long): Int =
        dao.insertView(
            CollectionImageViewEntity(
                collectionTypeId = typeId,
                name = name,
                nameKey = nameKey,
                position = position,
                createdAt = now,
            )
        ).toInt()

    override suspend fun updateView(view: ImageView, name: String, nameKey: String, position: Int) {
        dao.updateView(
            CollectionImageViewEntity(
                id = view.id,
                collectionTypeId = view.collectionTypeId,
                name = name,
                nameKey = nameKey,
                position = position,
                createdAt = view.createdAt,
            )
        )
    }

    override suspend fun deleteView(viewId: Int) = dao.deleteView(viewId)

    override suspend fun countViews(typeId: Int): Int = dao.countViews(typeId)

    override suspend fun maxViewPosition(typeId: Int): Int? = dao.maxViewPosition(typeId)

    override suspend fun countImagesForView(viewId: Int): Int = dao.countImagesForView(viewId)

    override suspend fun findViewByNameKey(typeId: Int, nameKey: String, excludeId: Int?): Int? =
        dao.findViewByNameKey(typeId, nameKey, excludeId)

    override suspend fun listFileKeysForType(typeId: Int): List<String> = dao.listFileKeysForType(typeId)

    override suspend fun listStoredImageKeys(): List<String> = dao.listAllFileKeys()

    override suspend fun deleteItemsForType(typeId: Int): Int = dao.deleteItemsForType(typeId)

    override suspend fun rebuildItemTagsForType(typeId: Int) {
        dao.deleteItemTagsForType(typeId)
        dao.insertItemTagsForTypeFromValues(typeId)
    }
}
