package com.searchai.app.domain.usecase

import com.searchai.app.domain.model.AnalysisHistoryItem
import com.searchai.app.domain.repository.AnalysisHistoryRepository
import kotlinx.coroutines.flow.Flow

/**
 * Use case exposing stored image analysis history as a reactive stream.
 *
 * Architectural foundation only; feature workflows will be added in later steps.
 */
class ObserveAnalysisHistoryUseCase(
    private val repository: AnalysisHistoryRepository,
) {
    operator fun invoke(): Flow<List<AnalysisHistoryItem>> = repository.observeHistory()
}
