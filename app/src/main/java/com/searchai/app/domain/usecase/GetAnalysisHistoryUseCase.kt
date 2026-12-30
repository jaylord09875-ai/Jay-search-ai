package com.searchai.app.domain.usecase

import com.searchai.app.domain.model.HistoryFilter
import com.searchai.app.domain.model.SavedHistoryReport
import com.searchai.app.domain.repository.AnalysisHistoryRepository
import kotlinx.coroutines.flow.Flow

/**
 * Observes saved local analysis reports and provides filter & detail loading helpers.
 */
class GetAnalysisHistoryUseCase(
    private val repository: AnalysisHistoryRepository,
) {
    operator fun invoke(): Flow<List<SavedHistoryReport>> = repository.observeSavedReports()

    suspend fun getById(id: Long): SavedHistoryReport? = repository.getReportById(id)

    companion object {
        const val RECENT_WINDOW_MS: Long = 7L * 24L * 60L * 60L * 1000L // 7 days

        fun applyFilter(
            reports: List<SavedHistoryReport>,
            filter: HistoryFilter,
            nowEpochMs: Long = System.currentTimeMillis(),
        ): List<SavedHistoryReport> {
            val recentCutoff = nowEpochMs - RECENT_WINDOW_MS
            return when (filter) {
                HistoryFilter.ALL -> reports
                HistoryFilter.FAVOURITES -> reports.filter { it.isFavourite }
                HistoryFilter.RECENT -> reports.filter { it.analysisDateEpochMs >= recentCutoff }
                HistoryFilter.WITH_DIALOGUES -> reports.filter { it.dialogueCount > 0 }
                HistoryFilter.MULTIPLE_CHARACTERS -> reports.filter { it.characterCount >= 2 }
            }
        }
    }
}
