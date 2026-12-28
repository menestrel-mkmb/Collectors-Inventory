package com.collector.inventory.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.collector.inventory.data.db.entity.TagEntity

@Dao
interface TagDao {
    @Query(
        """
        SELECT * FROM tags
        WHERE (:q IS NULL OR instr(name_key, :q) > 0)
        ORDER BY name COLLATE NOCASE ASC, id ASC
        LIMIT 500
        """
    )
    suspend fun list(q: String?): List<TagEntity>

    @Query("SELECT * FROM tags WHERE id = :id")
    suspend fun getById(id: Int): TagEntity?

    @Query("SELECT * FROM tags WHERE name_key = :nameKey LIMIT 1")
    suspend fun findByNameKey(nameKey: String): TagEntity?

    @Insert
    suspend fun insert(entity: TagEntity): Long

    @Query("SELECT id FROM tags WHERE id IN (:ids)")
    suspend fun existingIds(ids: List<Int>): List<Int>
}
