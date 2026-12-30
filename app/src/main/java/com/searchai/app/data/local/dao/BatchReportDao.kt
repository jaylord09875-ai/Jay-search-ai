package com.searchai.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.searchai.app.data.local.entity.BatchReportEntity
import kotlinx.coroutines.flow.Flow

/**
 * DAO for persisted combined multi-image comparison reports.
 */
@Dao
interface BatchReportDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BatchReportEntity): Long

    @Update
    suspend fun update(entity: BatchReportEntity)

    @Query("SELECT * FROM batch_reports WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): BatchReportEntity?

    @Query("SELECT * FROM batch_reports WHERE batch_id = :batchId LIMIT 1")
    suspend fun getByBatchId(batchId: String): BatchReportEntity?

    @Query("SELECT * FROM batch_reports ORDER BY created_at_epoch_ms DESC")
    fun observeAll(): Flow<List<BatchReportEntity>>

    @Query(
        """
        SELECT * FROM batch_reports
        WHERE title LIKE '%' || :query || '%' COLLATE NOCASE
           OR search_text LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY created_at_epoch_ms DESC
        """,
    )
    fun search(query: String): Flow<List<BatchReportEntity>>

    @Query("DELETE FROM batch_reports WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM batch_reports")
    suspend fun deleteAll()
}
