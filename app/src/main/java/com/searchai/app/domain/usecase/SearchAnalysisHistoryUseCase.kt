package com.searchai.app.domain.usecase

import com.searchai.app.domain.model.HistoryFilter
import com.searchai.app.domain.model.SavedHistoryReport
import com.searchai.app.domain.repository.AnalysisHistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Performs offline local search across report title, image name, main subject,
 * character names, and extracted dialogue text, combined with [HistoryFilter].
 */
class SearchAnalysisHistoryUseCase(
    private val repository: AnalysisHistoryRepository,
) {
    operator fun invoke(
        query: String,
        filter: HistoryFilter = HistoryFilter.ALL,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Flow<List<SavedHistoryReport>> {
        return repository.searchSavedReports(query).map { results ->
            GetAnalysisHistoryUseCase.applyFilter(results, filter, nowEpochMs)
        }
    }

    companion object {
        /**
         * Pure in-memory matching helper (mirrors DAO SQL search for unit testing and consistency).
         */
        fun matchesQuery(report: SavedHistoryReport, rawQuery: String): Boolean {
            val q = rawQuery.trim()
            if (q.isEmpty()) return true
            if (report.title.contains(q, ignoreCase = true)) return true
            if (report.imageName.contains(q, ignoreCase = true)) return true
            if (report.mainSubject.contains(q, ignoreCase = true)) return true
            if (report.payload.structured?.characters?.any { it.name.contains(q, ignoreCase = true) } == true) {
                return true
            }
            if (report.payload.structured?.dialogues?.any { entry ->
                    entry.text.contains(q, ignoreCase = true) ||
                        report.payload.editedDialogues[entry.dialogueId]?.contains(q, ignoreCase = true) == true
                } == true
            ) {
                return true
            }
            return false
        }
    }
}
