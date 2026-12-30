package com.searchai.app.domain.model

import kotlinx.serialization.Serializable

/**
 * Lifecycle state of a persisted image analysis entry.
 */
@Serializable
enum class AnalysisStatus {
    PENDING,
    COMPLETED,
    FAILED,
}

/**
 * Domain representation of a single image analysis history entry.
 */
@Serializable
data class AnalysisHistoryItem(
    val id: Long = 0L,
    val imageMetadataId: Long,
    val prompt: String? = null,
    val status: AnalysisStatus,
    val modelIdentifier: String? = null,
    val createdAtEpochMs: Long,
    val completedAtEpochMs: Long? = null,
)
