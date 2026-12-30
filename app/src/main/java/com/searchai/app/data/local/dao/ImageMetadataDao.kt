package com.searchai.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.searchai.app.data.local.entity.ImageMetadataEntity
import kotlinx.coroutines.flow.Flow

/**
 * Minimal Data Access Object prepared for local image metadata storage.
 */
@Dao
interface ImageMetadataDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: ImageMetadataEntity): Long

    @Query("SELECT * FROM image_metadata WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ImageMetadataEntity?

    @Query("SELECT * FROM image_metadata ORDER BY created_at_epoch_ms DESC")
    fun observeAll(): Flow<List<ImageMetadataEntity>>

    @Query("DELETE FROM image_metadata WHERE id = :id")
    suspend fun deleteById(id: Long)
}
