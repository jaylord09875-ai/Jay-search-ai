package com.searchai.app.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room entity persisting combined multi-image analysis & comparison reports (Room v3, Module 9).
 */
@Entity(
    tableName = "batch_reports",
    indices = [
        Index(value = ["batch_id"]),
        Index(value = ["created_at_epoch_ms"]),
    ],
)
data class BatchReportEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "batch_id")
    val batchId: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
    @ColumnInfo(name = "total_images")
    val totalImages: Int,
    @ColumnInfo(name = "completed_images")
    val completedImages: Int,
    @ColumnInfo(name = "failed_images")
    val failedImages: Int,
    @ColumnInfo(name = "cancelled_images")
    val cancelledImages: Int = 0,
    @ColumnInfo(name = "search_text")
    val searchText: String = "",
    @ColumnInfo(name = "combined_report_json")
    val combinedReportJson: String,
    @ColumnInfo(name = "thumbnail_paths_json")
    val thumbnailPathsJson: String = "[]",
)
