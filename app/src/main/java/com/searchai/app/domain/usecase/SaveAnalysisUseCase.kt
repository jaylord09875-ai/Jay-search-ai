package com.searchai.app.domain.usecase

import com.searchai.app.domain.model.SaveReportRequest
import com.searchai.app.domain.model.SaveReportResult
import com.searchai.app.domain.repository.AnalysisHistoryRepository

/**
 * Validates and persists a completed analysis report offline (supports Save, Save As, Update).
 */
class SaveAnalysisUseCase(
    private val repository: AnalysisHistoryRepository,
) {
    suspend operator fun invoke(request: SaveReportRequest): SaveReportResult {
        return repository.saveReport(request)
    }

    suspend fun rename(id: Long, newTitle: String): Result<Unit> {
        return repository.renameReport(id, newTitle)
    }

    suspend fun setFavourite(id: Long, isFavourite: Boolean): Result<Unit> {
        return repository.setFavourite(id, isFavourite)
    }
}
