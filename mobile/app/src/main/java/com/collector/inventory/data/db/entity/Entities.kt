package com.collector.inventory.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "collection_types",
    indices = [Index(value = ["name_key"], unique = true)],
)
data class CollectionTypeEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    @ColumnInfo(name = "name_key") val nameKey: String,
    val description: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "field_definitions",
    foreignKeys = [
        ForeignKey(
            entity = CollectionTypeEntity::class,
            parentColumns = ["id"],
            childColumns = ["collection_type_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["collection_type_id", "name_key"], unique = true),
        Index(value = ["collection_type_id", "position", "id"]),
    ],
)
data class FieldDefinitionEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    @ColumnInfo(name = "collection_type_id") val collectionTypeId: Int,
    val name: String,
    @ColumnInfo(name = "name_key") val nameKey: String,
    @ColumnInfo(name = "field_type") val fieldType: String,
    val required: Boolean,
    val options: String?,
    @ColumnInfo(name = "default_value") val defaultValue: String?,
    val position: Int,
    @ColumnInfo(name = "is_system") val isSystem: Boolean,
    @ColumnInfo(name = "system_key") val systemKey: String?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "collection_image_views",
    foreignKeys = [
        ForeignKey(
            entity = CollectionTypeEntity::class,
            parentColumns = ["id"],
            childColumns = ["collection_type_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["collection_type_id", "name_key"], unique = true),
        Index(value = ["collection_type_id", "position", "id"]),
    ],
)
data class CollectionImageViewEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    @ColumnInfo(name = "collection_type_id") val collectionTypeId: Int,
    val name: String,
    @ColumnInfo(name = "name_key") val nameKey: String,
    val position: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "items",
    foreignKeys = [
        ForeignKey(
            entity = CollectionTypeEntity::class,
            parentColumns = ["id"],
            childColumns = ["collection_type_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["collection_type_id", "created_at", "id"]),
        Index(value = ["collection_type_id", "name"]),
    ],
)
data class ItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    @ColumnInfo(name = "collection_type_id") val collectionTypeId: Int,
    val name: String,
    @ColumnInfo(name = "name_search") val nameSearch: String,
    val quantity: Int,
    @ColumnInfo(name = "custom_data", defaultValue = "'{}'") val customData: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "item_values",
    foreignKeys = [
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = FieldDefinitionEntity::class,
            parentColumns = ["id"],
            childColumns = ["field_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["item_id", "field_id"]),
        Index(value = ["field_id", "item_id"]),
        Index(value = ["field_id", "value_text", "item_id"]),
        Index(value = ["field_id", "value_num", "item_id"]),
    ],
)
data class ItemValueEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "item_id") val itemId: Int,
    @ColumnInfo(name = "field_id") val fieldId: Int,
    @ColumnInfo(name = "value_text") val valueText: String?,
    @ColumnInfo(name = "value_search") val valueSearch: String?,
    @ColumnInfo(name = "value_num") val valueNum: Long?,
)

@Entity(
    tableName = "item_images",
    foreignKeys = [
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CollectionImageViewEntity::class,
            parentColumns = ["id"],
            childColumns = ["image_view_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["file_path"], unique = true),
        Index(value = ["item_id", "image_view_id"], unique = true),
        Index(value = ["item_id"]),
        Index(value = ["image_view_id"]),
    ],
)
data class ItemImageEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    @ColumnInfo(name = "item_id") val itemId: Int,
    @ColumnInfo(name = "image_view_id") val imageViewId: Int,
    @ColumnInfo(name = "file_path") val filePath: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "tags",
    indices = [Index(value = ["name_key"], unique = true)],
)
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    @ColumnInfo(name = "name_key") val nameKey: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

@Entity(
    tableName = "item_tags",
    primaryKeys = ["item_id", "tag_id"],
    foreignKeys = [
        ForeignKey(
            entity = ItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["item_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tag_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["tag_id", "item_id"])],
)
data class ItemTagEntity(
    @ColumnInfo(name = "item_id") val itemId: Int,
    @ColumnInfo(name = "tag_id") val tagId: Int,
)
