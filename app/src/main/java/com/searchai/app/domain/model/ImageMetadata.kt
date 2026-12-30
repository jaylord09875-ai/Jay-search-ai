package com.searchai.app.domain.model

import kotlinx.serialization.Serializable

/**
 * Domain representation of stored image metadata.
 */
@Serializable
data class ImageMetadata(
    val id: Long = 0L,
    val localUri: String,
    val fileName: String,
    val mimeType: String,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val sizeBytes: Long? = null,
    val capturedAtEpochMs: Long? = null,
    val createdAtEpochMs: Long,
)
