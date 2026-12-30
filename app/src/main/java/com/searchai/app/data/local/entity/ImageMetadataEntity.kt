package com.searchai.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Room entity storing metadata for locally referenced images.
 */
@Entity(tableName = "image_metadata")
data class ImageMetadataEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "local_uri")
    val localUri: String,
    @ColumnInfo(name = "file_name")
    val fileName: String,
    @ColumnInfo(name = "mime_type")
    val mimeType: String,
    @ColumnInfo(name = "width_px")
    val widthPx: Int? = null,
    @ColumnInfo(name = "height_px")
    val heightPx: Int? = null,
    @ColumnInfo(name = "size_bytes")
    val sizeBytes: Long? = null,
    @ColumnInfo(name = "captured_at_epoch_ms")
    val capturedAtEpochMs: Long? = null,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
)
