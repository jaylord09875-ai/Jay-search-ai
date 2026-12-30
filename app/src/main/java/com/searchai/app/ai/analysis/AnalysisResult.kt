package com.searchai.app.ai.analysis

import kotlinx.serialization.Serializable

/**
 * Output contract for future on-device image analysis.
 *
 * Architectural placeholder only: no fake or mock AI outputs are produced in Step 1.
 */
@Serializable
sealed interface AnalysisResult {
    val requestId: String

    @Serializable
    data class Completed(
        override val requestId: String,
        val summary: String,
        val labels: List<String>,
        val rawOutput: String,
        val modelId: String,
        val inferenceDurationMs: Long,
        val completedAtEpochMs: Long,
    ) : AnalysisResult

    @Serializable
    data class NotSupported(
        override val requestId: String,
        val reason: String,
    ) : AnalysisResult

    @Serializable
    data class Failed(
        override val requestId: String,
        val errorMessage: String,
    ) : AnalysisResult
}
