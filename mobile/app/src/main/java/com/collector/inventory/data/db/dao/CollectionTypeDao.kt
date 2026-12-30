package com.collector.inventory.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.collector.inventory.data.db.entity.CollectionImageViewEntity
import com.collector.inventory.data.db.entity.CollectionTypeEntity
import com.collector.inventory.data.db.entity.FieldDefinitionEntity
import kotlinx.coroutines.flow.Flow

data class TypeSummaryRow(
    @Embedded val type: CollectionTypeEntity,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    @ColumnInfo(name = "total_quantity") val totalQuantity: Long,
    @ColumnInfo(name = "field_count") val fieldCount: Int,
    @ColumnInfo(name = "image_view_count") val imageViewCount: Int,
)

data class TypeCountsRow(
    @ColumnInfo(name = "item_count") val itemCount: Int,
    @ColumnInfo(name = "total_quantity") val totalQuantity: Long,
)

data class ViewRow(
    @Embedded val view: CollectionImageViewEntity,
    @ColumnInfo(name = "usage_count") val usageCount: Int,
)

data class FieldUsageRow(
    @ColumnInfo(name = "field_id") val fieldId: Int,
    @ColumnInfo(name = "usage_count") val usageCount: Int,
)

const val TYPE_SUMMARY_SELECT = """
SELECT ct.*,
  (SELECT COUNT(*) FROM items i WHERE i.collection_type_id = ct.id) AS item_count,
  (SELECT COALESCE(SUM(i.quantity), 0) FROM items i WHERE i.collection_type_id = ct.id) AS total_quantity,
  (SELECT COUNT(*) FROM field_definitions f WHERE f.collection_type_id = ct.id) AS field_count,
  (SELECT COUNT(*) FROM collection_image_views v WHERE v.collection_type_id = ct.id) AS image_view_count
FROM collection_types ct
"""

@Dao
interface CollectionTypeDao {
    @Query("$TYPE_SUMMARY_SELECT ORDER BY ct.name COLLATE NOCASE ASC, ct.id ASC")
    fun observeTypeSummaries(): Flow<List<TypeSummaryRow>>

    @Query("$TYPE_SUMMARY_SELECT ORDER BY ct.name COLLATE NOCASE ASC, ct.id ASC")
    suspend fun listTypeSummaries(): List<TypeSummaryRow>

    @Query("SELECT * FROM collection_types WHERE id = :id")
    suspend fun getType(id: Int): CollectionTypeEntity?

    @Query(
        """
        SELECT (SELECT COUNT(*) FROM items WHERE collection_type_id = :id) AS item_count,
               (SELECT COALESCE(SUM(quantity), 0) FROM items WHERE collection_type_id = :id) AS total_quantity
        """
    )
    suspend fun getTypeCounts(id: Int): TypeCountsRow

    @Query("SELECT id FROM collection_types WHERE name_key = :nameKey AND (:excludeId IS NULL OR id != :excludeId) LIMIT 1")
    suspend fun findTypeByNameKey(nameKey: String, excludeId: Int?): Int?

    @Insert
    suspend fun insertType(entity: CollectionTypeEntity): Long

    @Update
    suspend fun updateType(entity: CollectionTypeEntity)

    @Query("DELETE FROM collection_types WHERE id = :id")
    suspend fun deleteType(id: Int)

    @Query("UPDATE collection_types SET updated_at = :now WHERE id = :id")
    suspend fun touchType(id: Int, now: Long)

    @Query("SELECT * FROM field_definitions WHERE collection_type_id = :typeId ORDER BY position ASC, id ASC")
    suspend fun listFields(typeId: Int): List<FieldDefinitionEntity>

    @Query("SELECT * FROM field_definitions WHERE collection_type_id = :typeId AND id = :fieldId")
    suspend fun getField(typeId: Int, fieldId: Int): FieldDefinitionEntity?

    @Query("SELECT id FROM field_definitions WHERE collection_type_id = :typeId AND name_key = :nameKey AND (:excludeId IS NULL OR id != :excludeId) LIMIT 1")
    suspend fun findFieldByNameKey(typeId: Int, nameKey: String, excludeId: Int?): Int?

    @Insert
    suspend fun insertField(entity: FieldDefinitionEntity): Long

    @Update
    suspend fun updateField(entity: FieldDefinitionEntity)

    @Query("DELETE FROM field_definitions WHERE id = :fieldId")
    suspend fun deleteField(fieldId: Int)

    @Query("UPDATE field_definitions SET position = :position, updated_at = :now WHERE id = :id")
    suspend fun updateFieldPosition(id: Int, position: Int, now: Long)

    @Query("SELECT COUNT(*) FROM field_definitions WHERE collection_type_id = :typeId")
    suspend fun countFields(typeId: Int): Int

    @Query("SELECT MAX(position) FROM field_definitions WHERE collection_type_id = :typeId")
    suspend fun maxFieldPosition(typeId: Int): Int?

    @Query("SELECT COUNT(DISTINCT item_id) FROM item_values WHERE field_id = :fieldId")
    suspend fun countFieldUsage(fieldId: Int): Int

    @Query(
        """
        SELECT field_id AS field_id, COUNT(DISTINCT item_id) AS usage_count
        FROM item_values
        WHERE field_id IN (SELECT id FROM field_definitions WHERE collection_type_id = :typeId)
        GROUP BY field_id
        """
    )
    suspend fun fieldUsageMap(typeId: Int): List<FieldUsageRow>

    @Query("SELECT COUNT(DISTINCT item_id) FROM item_values WHERE field_id = :fieldId AND value_text IN (:optionIds)")
    suspend fun countItemsUsingOptions(fieldId: Int, optionIds: List<String>): Int

    @Query(
        """
        UPDATE items
        SET custom_data = json_remove(custom_data, '$."' || :fieldId || '"'), updated_at = :now
        WHERE collection_type_id = :typeId
          AND json_type(custom_data, '$."' || :fieldId || '"') IS NOT NULL
        """
    )
    suspend fun removeFieldKeyFromCustomData(typeId: Int, fieldId: Int, now: Long): Int

    @Query(
        """
        SELECT v.*, (
          SELECT COUNT(*) FROM item_images ii
          JOIN items i ON i.id = ii.item_id
          WHERE ii.image_view_id = v.id
        ) AS usage_count
        FROM collection_image_views v
        WHERE v.collection_type_id = :typeId
        ORDER BY v.position ASC, v.id ASC
        """
    )
    suspend fun listViews(typeId: Int): List<ViewRow>

    @Query("SELECT * FROM collection_image_views WHERE collection_type_id = :typeId AND id = :viewId")
    suspend fun getView(typeId: Int, viewId: Int): CollectionImageViewEntity?

    @Query("SELECT id FROM collection_image_views WHERE collection_type_id = :typeId AND name_key = :nameKey AND (:excludeId IS NULL OR id != :excludeId) LIMIT 1")
    suspend fun findViewByNameKey(typeId: Int, nameKey: String, excludeId: Int?): Int?

    @Insert
    suspend fun insertView(entity: CollectionImageViewEntity): Long

    @Update
    suspend fun updateView(entity: CollectionImageViewEntity)

    @Query("DELETE FROM collection_image_views WHERE id = :viewId")
    suspend fun deleteView(viewId: Int)

    @Query("SELECT COUNT(*) FROM collection_image_views WHERE collection_type_id = :typeId")
    suspend fun countViews(typeId: Int): Int

    @Query("SELECT MAX(position) FROM collection_image_views WHERE collection_type_id = :typeId")
    suspend fun maxViewPosition(typeId: Int): Int?

    @Query("SELECT COUNT(*) FROM item_images WHERE image_view_id = :viewId")
    suspend fun countImagesForView(viewId: Int): Int

    @Query(
        """
        SELECT ii.file_path FROM item_images ii
        JOIN items i ON i.id = ii.item_id
        WHERE i.collection_type_id = :typeId
        """
    )
    suspend fun listFileKeysForType(typeId: Int): List<String>

    @Query("SELECT file_path FROM item_images")
    suspend fun listAllFileKeys(): List<String>

    @Query("DELETE FROM items WHERE collection_type_id = :typeId")
    suspend fun deleteItemsForType(typeId: Int): Int

    @Query("DELETE FROM item_tags WHERE item_id IN (SELECT id FROM items WHERE collection_type_id = :typeId)")
    suspend fun deleteItemTagsForType(typeId: Int)

    @Query(
        """
        INSERT OR IGNORE INTO item_tags (item_id, tag_id)
        SELECT DISTINCT iv.item_id, iv.value_num
        FROM item_values iv
        JOIN field_definitions fd ON fd.id = iv.field_id
        WHERE fd.collection_type_id = :typeId AND fd.field_type = 'tags' AND iv.value_num IS NOT NULL
        """
    )
    suspend fun insertItemTagsForTypeFromValues(typeId: Int)
}
