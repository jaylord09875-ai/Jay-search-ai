package com.searchai.app.ai.analysis

import kotlinx.serialization.Serializable

/**
 * Input request contract for future on-device image analysis.
 *
 * Architectural placeholder only. No image loading or inference is performed in Step 1.
 */
@Serializable
data class AnalysisRequest(
    val requestId: String,
    val imageUri: String,
    val prompt: String? = null,
    val mimeType: String? = null,
    val requestedAtEpochMs: Long,
)
