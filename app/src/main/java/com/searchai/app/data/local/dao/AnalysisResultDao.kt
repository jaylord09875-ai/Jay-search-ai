package com.searchai.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.searchai.app.data.local.entity.AnalysisResultEntity
import kotlinx.coroutines.flow.Flow

/**
 * Minimal Data Access Object prepared for structured analysis results.
 */
@Dao
interface AnalysisResultDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AnalysisResultEntity): Long

    @Query("SELECT * FROM analysis_results WHERE history_id = :historyId ORDER BY created_at_epoch_ms DESC")
    fun observeByHistoryId(historyId: Long): Flow<List<AnalysisResultEntity>>

    @Query("DELETE FROM analysis_results WHERE id = :id")
    suspend fun deleteById(id: Long)
}
