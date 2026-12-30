package com.searchai.app.domain.usecase

import com.searchai.app.domain.repository.AnalysisHistoryRepository

/**
 * Deletes single, selected, or all saved reports while preserving any images still referenced
 * by other saved reports.
 */
class DeleteAnalysisUseCase(
    private val repository: AnalysisHistoryRepository,
) {
    suspend fun deleteOne(id: Long): Result<Unit> = repository.deleteReport(id)

    suspend fun deleteSelected(ids: Collection<Long>): Result<Unit> =
        repository.deleteReports(ids.toList())

    suspend fun deleteAll(): Result<Unit> = repository.deleteAllReports()
}
