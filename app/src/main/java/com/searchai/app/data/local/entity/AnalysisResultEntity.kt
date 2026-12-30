package com.searchai.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity storing structured output produced by a future local analysis run.
 */
@Entity(
    tableName = "analysis_results",
    foreignKeys = [
        ForeignKey(
            entity = AnalysisHistoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["history_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["history_id"]),
    ],
)
data class AnalysisResultEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "history_id")
    val historyId: Long,
    @ColumnInfo(name = "summary")
    val summary: String,
    @ColumnInfo(name = "raw_output")
    val rawOutput: String,
    @ColumnInfo(name = "labels_json")
    val labelsJson: String,
    @ColumnInfo(name = "confidence_score")
    val confidenceScore: Float? = null,
    @ColumnInfo(name = "inference_duration_ms")
    val inferenceDurationMs: Long? = null,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
)
