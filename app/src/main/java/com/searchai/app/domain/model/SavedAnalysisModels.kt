package com.searchai.app.domain.model

import androidx.compose.runtime.Immutable
import com.searchai.app.ai.analysis.OcrAnalysisOutput
import com.searchai.app.ai.analysis.OcrTextBlock
import com.searchai.app.ai.analysis.StructuredImageAnalysis
import com.searchai.app.ai.engine.ExecutionBackend
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Serializable representation of offline OCR results stored alongside a saved report.
 */
@Immutable
@Serializable
data class SavedOcrBlock(
    val text: String,
    val language: String,
    val script: String,
    val boundingBoxLabel: String? = null,
)

@Immutable
@Serializable
data class SavedOcrPayload(
    val rawText: String = "",
    val blocks: List<SavedOcrBlock> = emptyList(),
    val detectedLanguages: List<String> = emptyList(),
    val engineName: String = "",
    val durationMs: Long = 0L,
) {
    fun toOcrOutput(): OcrAnalysisOutput = OcrAnalysisOutput(
        rawText = rawText,
        blocks = blocks.map {
            OcrTextBlock(
                text = it.text,
                language = it.language,
                script = it.script,
                boundingBoxLabel = it.boundingBoxLabel,
            )
        },
        detectedLanguages = detectedLanguages,
        engineName = engineName,
        durationMs = durationMs,
    )

    companion object {
        fun fromOcrOutput(output: OcrAnalysisOutput?): SavedOcrPayload? {
            if (output == null) return null
            return SavedOcrPayload(
                rawText = output.rawText,
                blocks = output.blocks.map {
                    SavedOcrBlock(
                        text = it.text,
                        language = it.language,
                        script = it.script,
                        boundingBoxLabel = it.boundingBoxLabel,
                    )
                },
                detectedLanguages = output.detectedLanguages,
                engineName = output.engineName,
                durationMs = output.durationMs,
            )
        }
    }
}

/**
 * Full self-contained JSON payload stored in `analysis_history.complete_analysis_json`.
 * Preserves the original AI output, OCR text, and any user-saved dialogue edits separately.
 */
@Immutable
@Serializable
data class SavedAnalysisPayload(
    @SerialName("structured")
    val structured: StructuredImageAnalysis? = null,
    @SerialName("ocr")
    val ocr: SavedOcrPayload? = null,
    @SerialName("raw_ai_output")
    val rawAiOutput: String = "",
    @SerialName("backend_used")
    val backendUsed: ExecutionBackend = ExecutionBackend.CPU,
    @SerialName("inference_duration_ms")
    val inferenceDurationMs: Long = 0L,
    @SerialName("vision_input_verified")
    val visionInputVerified: Boolean = false,
    @SerialName("edited_dialogues")
    val editedDialogues: Map<String, String> = emptyMap(),
    @SerialName("mime_type")
    val mimeType: String? = null,
    @SerialName("format_label")
    val formatLabel: String? = null,
    @SerialName("orientation_degrees")
    val orientationDegrees: Int? = null,
)

/**
 * Complete domain model for a saved offline analysis report.
 */
@Immutable
data class SavedHistoryReport(
    val id: Long,
    val title: String,
    val imageUri: String,
    val managedImagePath: String,
    val imageName: String,
    val imageWidth: Int?,
    val imageHeight: Int?,
    val imageSize: Long?,
    val analysisDateEpochMs: Long,
    val imageDescription: String,
    val mainSubject: String,
    val characterCount: Int,
    val dialogueCount: Int,
    val isFavourite: Boolean,
    val modelIdentifier: String?,
    val completeAnalysisJson: String,
    val payload: SavedAnalysisPayload,
)

/**
 * Filters supported on the offline History screen (Module 4).
 */
enum class HistoryFilter(val label: String) {
    ALL("All"),
    FAVOURITES("Favourites"),
    RECENT("Recent"),
    WITH_DIALOGUES("With Dialogues"),
    MULTIPLE_CHARACTERS("Multiple Characters"),
}

/**
 * Supported report export formats (Module 7).
 */
enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    TXT("Export as TXT", "txt", "text/plain"),
    JSON("Export as JSON", "json", "application/json"),
}

/**
 * Request to save or update a completed analysis report.
 */
data class SaveReportRequest(
    val existingReportId: Long? = null,
    val title: String,
    val imageUri: String,
    val sourceFilePath: String?,
    val imageName: String,
    val imageWidth: Int?,
    val imageHeight: Int?,
    val imageSize: Long?,
    val mimeType: String?,
    val modelIdentifier: String?,
    val payload: SavedAnalysisPayload,
    val forceSaveAsNew: Boolean = false,
)

/**
 * Explicit outcomes for saving a report (handles duplicate prevention cleanly).
 */
sealed interface SaveReportResult {
    data class Saved(val reportId: Long, val updatedExisting: Boolean) : SaveReportResult
    data class DuplicateDetected(val existingReportId: Long, val existingTitle: String) : SaveReportResult
    data class Rejected(val reason: String) : SaveReportResult
}
