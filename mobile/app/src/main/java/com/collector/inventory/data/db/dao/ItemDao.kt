package com.collector.inventory.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.sqlite.db.SimpleSQLiteQuery
import com.collector.inventory.data.db.entity.ItemEntity
import com.collector.inventory.data.db.entity.ItemImageEntity
import com.collector.inventory.data.db.entity.ItemTagEntity
import com.collector.inventory.data.db.entity.ItemValueEntity

data class TotalsRow(
    @ColumnInfo(name = "total_items") val totalItems: Long,
    @ColumnInfo(name = "total_quantity") val totalQuantity: Long,
)

data class IdRow(val id: Int)

data class ImageWithViewRow(
    @Embedded val image: ItemImageEntity,
    @ColumnInfo(name = "image_view_name") val imageViewName: String,
    @ColumnInfo(name = "view_position") val viewPosition: Int,
)

data class ItemTagRow(
    @ColumnInfo(name = "item_id") val itemId: Int,
    val id: Int,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

data class ImageFileRow(
    @ColumnInfo(name = "item_id") val itemId: Int,
    @ColumnInfo(name = "file_path") val filePath: String,
)

@Dao
interface ItemDao {
    @RawQuery
    suspend fun rawTotals(query: SimpleSQLiteQuery): TotalsRow?

    @RawQuery
    suspend fun rawPageIds(query: SimpleSQLiteQuery): List<IdRow>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun getRawItem(id: Int): ItemEntity?

    @Query("SELECT * FROM items WHERE id IN (:ids)")
    suspend fun getItemsByIds(ids: List<Int>): List<ItemEntity>

    @Insert
    suspend fun insertItem(entity: ItemEntity): Long

    @Update
    suspend fun updateItem(entity: ItemEntity)

    @Query("DELETE FROM items WHERE id = :id")
    suspend fun deleteItem(id: Int)

    @Query("SELECT id FROM items WHERE collection_type_id = :typeId")
    suspend fun listItemIdsForType(typeId: Int): List<Int>

    @Query("DELETE FROM items WHERE collection_type_id = :typeId")
    suspend fun deleteItemsByType(typeId: Int): Int

    @Query("UPDATE items SET updated_at = :now WHERE id = :id")
    suspend fun touchItem(id: Int, now: Long)

    @Query(
        """
        SELECT ii.*, v.name AS image_view_name, v.position AS view_position
        FROM item_images ii
        JOIN collection_image_views v ON v.id = ii.image_view_id
        WHERE ii.item_id = :itemId
        ORDER BY v.position ASC, ii.image_view_id ASC
        """
    )
    suspend fun listImagesForItem(itemId: Int): List<ImageWithViewRow>

    @Query(
        """
        SELECT ii.*, v.name AS image_view_name, v.position AS view_position
        FROM item_images ii
        JOIN collection_image_views v ON v.id = ii.image_view_id
        WHERE ii.item_id IN (:itemIds)
        ORDER BY ii.item_id ASC, v.position ASC, ii.image_view_id ASC
        """
    )
    suspend fun listImagesForItems(itemIds: List<Int>): List<ImageWithViewRow>

    @Query("SELECT * FROM item_images WHERE item_id = :itemId AND image_view_id = :viewId")
    suspend fun getImageForView(itemId: Int, viewId: Int): ItemImageEntity?

    @Insert
    suspend fun insertImage(entity: ItemImageEntity): Long

    @Update
    suspend fun updateImage(entity: ItemImageEntity)

    @Query("DELETE FROM item_images WHERE item_id = :itemId AND image_view_id = :viewId")
    suspend fun deleteImage(itemId: Int, viewId: Int)

    @Query("SELECT item_id AS item_id, file_path AS file_path FROM item_images")
    suspend fun listImageFiles(): List<ImageFileRow>

    @Query("DELETE FROM item_values WHERE item_id = :itemId")
    suspend fun deleteItemValues(itemId: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItemValues(rows: List<ItemValueEntity>)

    @Query("DELETE FROM item_tags WHERE item_id = :itemId")
    suspend fun deleteItemTags(itemId: Int)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemTags(rows: List<ItemTagEntity>)

    @Query(
        """
        SELECT it.item_id AS item_id, t.id AS id, t.name AS name, t.created_at AS created_at
        FROM item_tags it
        JOIN tags t ON t.id = it.tag_id
        WHERE it.item_id IN (:itemIds)
        ORDER BY t.name COLLATE NOCASE ASC, t.id ASC
        """
    )
    suspend fun listTagsForItems(itemIds: List<Int>): List<ItemTagRow>

    @Query("DELETE FROM item_values WHERE field_id = :fieldId")
    suspend fun deleteItemValuesForField(fieldId: Int)
}
