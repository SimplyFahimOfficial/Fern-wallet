package com.fernwallet.data.db.dao.read

import androidx.room.Dao
import androidx.room.MapColumn
import androidx.room.Query
import com.fernwallet.data.db.entity.TagAssociationEntity
import java.util.UUID

@Dao
interface TagAssociationDao {
    @Query("SELECT * FROM tags_association")
    suspend fun findAll(): List<TagAssociationEntity>

    @Query("SELECT * FROM tags_association WHERE tagId = :id")
    suspend fun findById(id: UUID): TagAssociationEntity?

    @Query("SELECT * FROM tags_association WHERE associatedId = :associatedId")
    suspend fun findByAssociatedId(associatedId: UUID): TagAssociationEntity?

    @Query("SELECT * FROM tags_association WHERE associatedId IN (:associatedIds)")
    suspend fun findAllByAssociatedIds(associatedIds: List<UUID>): List<TagAssociationEntity>

    @Suppress(
        "ArgumentListWrapping",
        "ParameterListWrapping",
        "AnnotationOnSeparateLine",
        "MaximumLineLength",
        "MaxLineLength"
    )
    @Query("SELECT * FROM tags_association WHERE tagId in (:tagIds)")
    suspend fun findByAllAssociatedIdForTagId(tagIds: List<UUID>): Map<@MapColumn(columnName = "tagId") UUID, List<TagAssociationEntity>>
}