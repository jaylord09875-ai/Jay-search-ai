package com.searchai.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.searchai.app.data.local.entity.AnalysisHistoryEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for persisted local analysis history reports.
 */
@Dao
interface AnalysisHistoryDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: AnalysisHistoryEntity): Long

    @Update
    suspend fun update(entity: AnalysisHistoryEntity)

    @Query("SELECT * FROM analysis_history WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AnalysisHistoryEntity?

    @Query("SELECT * FROM analysis_history ORDER BY CASE WHEN analysis_date > 0 THEN analysis_date ELSE created_at_epoch_ms END DESC")
    fun observeAll(): Flow<List<AnalysisHistoryEntity>>

    @Query("SELECT * FROM analysis_history WHERE is_favourite = 1 ORDER BY CASE WHEN analysis_date > 0 THEN analysis_date ELSE created_at_epoch_ms END DESC")
    fun observeFavourites(): Flow<List<AnalysisHistoryEntity>>

    @Query(
        """
        SELECT * FROM analysis_history
        WHERE title LIKE '%' || :query || '%' COLLATE NOCASE
           OR image_name LIKE '%' || :query || '%' COLLATE NOCASE
           OR main_subject LIKE '%' || :query || '%' COLLATE NOCASE
           OR character_names_search LIKE '%' || :query || '%' COLLATE NOCASE
           OR dialogue_text_search LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY CASE WHEN analysis_date > 0 THEN analysis_date ELSE created_at_epoch_ms END DESC
        """,
    )
    fun search(query: String): Flow<List<AnalysisHistoryEntity>>

    @Query("SELECT * FROM analysis_history WHERE content_fingerprint = :fingerprint LIMIT 1")
    suspend fun findByFingerprint(fingerprint: String): AnalysisHistoryEntity?

    @Query("UPDATE analysis_history SET title = :title WHERE id = :id")
    suspend fun renameReport(id: Long, title: String)

    @Query("UPDATE analysis_history SET is_favourite = :isFavourite WHERE id = :id")
    suspend fun setFavourite(id: Long, isFavourite: Boolean)

    @Query("SELECT COUNT(*) FROM analysis_history WHERE managed_image_path = :managedImagePath AND managed_image_path != ''")
    suspend fun countImageReferences(managedImagePath: String): Int

    @Query("SELECT managed_image_path FROM analysis_history WHERE id IN (:ids) AND managed_image_path != ''")
    suspend fun getManagedImagePathsByIds(ids: List<Long>): List<String>

    @Query("SELECT DISTINCT managed_image_path FROM analysis_history WHERE managed_image_path != ''")
    suspend fun getAllManagedImagePaths(): List<String>

    @Query("DELETE FROM analysis_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM analysis_history WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM analysis_history")
    suspend fun deleteAll()
}
