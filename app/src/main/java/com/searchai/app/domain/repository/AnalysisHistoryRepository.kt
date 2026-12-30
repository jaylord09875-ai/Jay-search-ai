package com.searchai.app.domain.repository

import com.searchai.app.domain.model.AnalysisHistoryItem
import com.searchai.app.domain.model.SaveReportRequest
import com.searchai.app.domain.model.SaveReportResult
import com.searchai.app.domain.model.SavedHistoryReport
import kotlinx.coroutines.flow.Flow

/**
 * Repository boundary for persisted image analysis history and saved reports.
 *
 * Keeps Step 1's [observeHistory] contract intact while exposing full Step 6 operations.
 */
interface AnalysisHistoryRepository {
    fun observeHistory(): Flow<List<AnalysisHistoryItem>>

    fun observeSavedReports(): Flow<List<SavedHistoryReport>>

    fun searchSavedReports(query: String): Flow<List<SavedHistoryReport>>

    suspend fun getReportById(id: Long): SavedHistoryReport?

    suspend fun saveReport(request: SaveReportRequest): SaveReportResult

    suspend fun renameReport(id: Long, newTitle: String): Result<Unit>

    suspend fun setFavourite(id: Long, isFavourite: Boolean): Result<Unit>

    suspend fun deleteReport(id: Long): Result<Unit>

    suspend fun deleteReports(ids: List<Long>): Result<Unit>

    suspend fun deleteAllReports(): Result<Unit>
}
