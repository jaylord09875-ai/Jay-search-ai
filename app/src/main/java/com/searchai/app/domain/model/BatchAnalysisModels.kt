package com.searchai.app.domain.model

import androidx.compose.runtime.Immutable
import com.searchai.app.ai.analysis.StructuredImageAnalysis
import com.searchai.app.ai.engine.ExecutionBackend
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Lifecycle state for an individual image inside a sequential batch queue (Module 3).
 */
@Serializable
enum class BatchItemStatus(val label: String) {
    PENDING("Pending"),
    PREPARING("Preparing"),
    PROCESSING("Analysing"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
}

/**
 * All 7 tabs on the Combined Batch Report screen (Module 8).
 */
enum class BatchReportTab(val label: String) {
    ALL_IMAGES("All Images"),
    INDIVIDUAL_RESULTS("Individual Results"),
    CHARACTER_COMPARISON("Characters"),
    DIALOGUE_COMPARISON("Dialogues"),
    SIMILARITIES("Similarities"),
    DIFFERENCES("Differences"),
    COMBINED_REPORT("Combined Report"),
}

/**
 * Represents one selected image in the multi-image queue.
 * Stores lightweight disk paths only — NEVER holds full-resolution Bitmaps in RAM (Module 10).
 */
@Immutable
data class BatchImageItem(
    val index: Int, // 1-based display index
    val itemId: String,
    val uriString: String,
    val fileName: String,
    val mimeType: String? = null,
    val formatLabel: String? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val sizeBytes: Long? = null,
    val orientationDegrees: Int? = null,
    val previewFilePath: String? = null,
    val processingFilePath: String? = null,
    val status: BatchItemStatus = BatchItemStatus.PENDING,
    val errorMessage: String? = null,
    val durationMs: Long = 0L,
    val savedIndividualReportId: Long? = null,
)

/**
 * Self-contained individual report stored inside [CombinedBatchReport.individualReports].
 * Original image-specific character IDs are preserved untouched (Module 5 & 7).
 */
@Immutable
@Serializable
data class IndividualBatchReport(
    @SerialName("image_index")
    val imageIndex: Int,
    @SerialName("item_id")
    val itemId: String,
    @SerialName("image_name")
    val imageName: String,
    @SerialName("managed_image_path")
    val managedImagePath: String = "",
    @SerialName("image_width")
    val imageWidth: Int? = null,
    @SerialName("image_height")
    val imageHeight: Int? = null,
    @SerialName("image_size_bytes")
    val imageSizeBytes: Long? = null,
    val status: BatchItemStatus = BatchItemStatus.COMPLETED,
    val structured: StructuredImageAnalysis? = null,
    @SerialName("raw_ai_output")
    val rawAiOutput: String = "",
    val ocr: SavedOcrPayload? = null,
    @SerialName("backend_used")
    val backendUsed: ExecutionBackend = ExecutionBackend.CPU,
    @SerialName("inference_duration_ms")
    val inferenceDurationMs: Long = 0L,
    @SerialName("error_message")
    val errorMessage: String? = null,
)

/**
 * Cross-image visual comparison of a single aspect across the 12 Module 4 dimensions.
 */
@Immutable
@Serializable
data class ComparisonAspect(
    val aspect: String,
    @SerialName("image_values")
    val imageValues: Map<String, String> = emptyMap(),
    val summary: String,
)

/**
 * Elements observed uniquely in one specific image.
 */
@Immutable
@Serializable
data class UniqueElementGroup(
    @SerialName("image_index")
    val imageIndex: Int,
    @SerialName("image_name")
    val imageName: String,
    val items: List<String> = emptyList(),
)

/**
 * Character comparison entry with strictly image-specific IDs (e.g. `Img1:C1`, `Img2:C2`).
 * Never asserts two visually similar characters are the same real person or identity (Module 5).
 */
@Immutable
@Serializable
data class CharacterComparisonEntry(
    @SerialName("first_image_index")
    val firstImageIndex: Int,
    @SerialName("first_character_id")
    val firstCharacterId: String, // image-specific e.g. Img1:C1
    @SerialName("first_character_name")
    val firstCharacterName: String,
    @SerialName("second_image_index")
    val secondImageIndex: Int,
    @SerialName("second_character_id")
    val secondCharacterId: String, // image-specific e.g. Img2:C1
    @SerialName("second_character_name")
    val secondCharacterName: String,
    @SerialName("label")
    val label: String, // e.g. "Potentially similar-looking characters" or "Distinct appearances"
    @SerialName("shared_attributes")
    val sharedAttributes: List<String> = emptyList(),
    @SerialName("different_attributes")
    val differentAttributes: List<String> = emptyList(),
    @SerialName("note")
    val note: String = "",
)

/**
 * Verbatim dialogue comparison row across images (Module 6).
 */
@Immutable
@Serializable
data class DialogueComparisonEntry(
    @SerialName("image_index")
    val imageIndex: Int,
    @SerialName("image_name")
    val imageName: String,
    @SerialName("dialogue_id")
    val dialogueId: String,
    @SerialName("character_id")
    val characterId: String, // image-specific e.g. Img1:C1 or ""
    @SerialName("character_name")
    val characterName: String,
    @SerialName("original_text")
    val originalText: String,
    val language: String,
    @SerialName("source_type")
    val sourceType: String,
    val confidence: Int,
    @SerialName("is_uncertain")
    val isUncertain: Boolean,
)

/**
 * Comparison section matching Module 7 JSON schema verbatim.
 */
@Immutable
@Serializable
data class MultiImageComparison(
    val similarities: List<String> = emptyList(),
    val differences: List<String> = emptyList(),
    @SerialName("unique_elements")
    val uniqueElements: List<UniqueElementGroup> = emptyList(),
    @SerialName("character_comparison")
    val characterComparison: List<CharacterComparisonEntry> = emptyList(),
    @SerialName("dialogue_comparison")
    val dialogueComparison: List<DialogueComparisonEntry> = emptyList(),
    val uncertainties: List<String> = emptyList(),
    @SerialName("aspect_breakdown")
    val aspectBreakdown: List<ComparisonAspect> = emptyList(),
)

/**
 * Complete combined multi-image report matching Module 7 JSON schema verbatim.
 */
@Immutable
@Serializable
data class CombinedBatchReport(
    @SerialName("batch_id")
    val batchId: String,
    val title: String = "Multi-Image Comparison",
    @SerialName("created_at_epoch_ms")
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    @SerialName("total_images")
    val totalImages: Int,
    @SerialName("completed_images")
    val completedImages: Int,
    @SerialName("failed_images")
    val failedImages: Int,
    @SerialName("cancelled_images")
    val cancelledImages: Int = 0,
    @SerialName("individual_reports")
    val individualReports: List<IndividualBatchReport> = emptyList(),
    val comparison: MultiImageComparison = MultiImageComparison(),
)

/**
 * Persisted batch report domain object loaded from Room v3 `batch_reports`.
 */
@Immutable
data class SavedBatchReport(
    val id: Long,
    val batchId: String,
    val title: String,
    val createdAtEpochMs: Long,
    val totalImages: Int,
    val completedImages: Int,
    val failedImages: Int,
    val cancelledImages: Int,
    val thumbnailPaths: List<String>,
    val report: CombinedBatchReport,
)
