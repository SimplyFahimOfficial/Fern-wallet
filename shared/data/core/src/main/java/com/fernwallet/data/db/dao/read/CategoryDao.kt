package com.fernwallet.data.db.dao.read

import androidx.room.Dao
import androidx.room.Query
import com.fernwallet.data.db.entity.CategoryEntity
import java.util.*

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE isDeleted = :deleted ORDER BY orderNum ASC")
    suspend fun findAll(deleted: Boolean = false): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun findById(id: UUID): CategoryEntity?

    /** Which of [ids] are categories now, read from the table: the authority for what a write may refer to. */
    @Query("SELECT id FROM categories WHERE id IN (:ids) AND isDeleted = 0")
    suspend fun findExistingIds(ids: List<UUID>): List<UUID>

    @Query("SELECT MAX(orderNum) FROM categories")
    suspend fun findMaxOrderNum(): Double?
}
