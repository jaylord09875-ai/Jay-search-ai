package com.searchai.app.domain.model

import kotlinx.serialization.Serializable

/**
 * Domain representation of a persisted analysis result.
 */
@Serializable
data class AnalysisResultRecord(
    val id: Long = 0L,
    val historyId: Long,
    val summary: String,
    val rawOutput: String,
    val labels: List<String> = emptyList(),
    val confidenceScore: Float? = null,
    val inferenceDurationMs: Long? = null,
    val createdAtEpochMs: Long,
)
