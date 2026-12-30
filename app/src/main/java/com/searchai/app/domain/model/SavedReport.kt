package com.searchai.app.domain.model

import kotlinx.serialization.Serializable

/**
 * Domain representation of a user-saved report derived from an analysis entry.
 */
@Serializable
data class SavedReport(
    val id: Long = 0L,
    val historyId: Long? = null,
    val title: String,
    val content: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)
