package com.searchai.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity representing a saved image analysis history record (schema v2).
 *
 * Preserves all v1 columns for non-destructive migration while storing full
 * Step 6 report metadata, search projections, managed local image path, and complete JSON.
 */
@Entity(
    tableName = "analysis_history",
    foreignKeys = [
        ForeignKey(
            entity = ImageMetadataEntity::class,
            parentColumns = ["id"],
            childColumns = ["image_metadata_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["image_metadata_id"]),
        Index(value = ["created_at_epoch_ms"]),
        Index(value = ["analysis_date"]),
        Index(value = ["is_favourite"]),
        Index(value = ["managed_image_path"]),
        Index(value = ["content_fingerprint"]),
    ],
)
data class AnalysisHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "image_metadata_id")
    val imageMetadataId: Long,
    @ColumnInfo(name = "prompt")
    val prompt: String? = null,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "model_identifier")
    val modelIdentifier: String? = null,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "completed_at_epoch_ms")
    val completedAtEpochMs: Long? = null,
    // Step 6 v2 columns (all defaulted for safe MIGRATION_1_2)
    @ColumnInfo(name = "title", defaultValue = "''")
    val title: String = "",
    @ColumnInfo(name = "image_uri", defaultValue = "''")
    val imageUri: String = "",
    @ColumnInfo(name = "managed_image_path", defaultValue = "''")
    val managedImagePath: String = "",
    @ColumnInfo(name = "image_name", defaultValue = "''")
    val imageName: String = "",
    @ColumnInfo(name = "image_width")
    val imageWidth: Int? = null,
    @ColumnInfo(name = "image_height")
    val imageHeight: Int? = null,
    @ColumnInfo(name = "image_size")
    val imageSize: Long? = null,
    @ColumnInfo(name = "analysis_date", defaultValue = "0")
    val analysisDate: Long = 0L,
    @ColumnInfo(name = "image_description", defaultValue = "''")
    val imageDescription: String = "",
    @ColumnInfo(name = "main_subject", defaultValue = "''")
    val mainSubject: String = "",
    @ColumnInfo(name = "complete_analysis_json", defaultValue = "''")
    val completeAnalysisJson: String = "",
    @ColumnInfo(name = "ocr_text", defaultValue = "''")
    val ocrText: String = "",
    @ColumnInfo(name = "character_names_search", defaultValue = "''")
    val characterNamesSearch: String = "",
    @ColumnInfo(name = "dialogue_text_search", defaultValue = "''")
    val dialogueTextSearch: String = "",
    @ColumnInfo(name = "character_count", defaultValue = "0")
    val characterCount: Int = 0,
    @ColumnInfo(name = "dialogue_count", defaultValue = "0")
    val dialogueCount: Int = 0,
    @ColumnInfo(name = "is_favourite", defaultValue = "0")
    val isFavourite: Boolean = false,
    @ColumnInfo(name = "image_content_hash", defaultValue = "''")
    val imageContentHash: String = "",
    @ColumnInfo(name = "content_fingerprint", defaultValue = "''")
    val contentFingerprint: String = "",
)
