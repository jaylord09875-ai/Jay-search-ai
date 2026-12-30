package com.searchai.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.searchai.app.data.local.entity.SavedReportEntity
import kotlinx.coroutines.flow.Flow

/**
 * Minimal Data Access Object prepared for user-saved reports.
 */
@Dao
interface SavedReportDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SavedReportEntity): Long

    @Query("SELECT * FROM saved_reports WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): SavedReportEntity?

    @Query("SELECT * FROM saved_reports ORDER BY updated_at_epoch_ms DESC")
    fun observeAll(): Flow<List<SavedReportEntity>>

    @Query("DELETE FROM saved_reports WHERE id = :id")
    suspend fun deleteById(id: Long)
}
