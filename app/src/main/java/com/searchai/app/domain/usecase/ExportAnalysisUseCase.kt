package com.searchai.app.domain.usecase

import com.searchai.app.ai.analysis.CharacterAnalysis
import com.searchai.app.ai.analysis.DialogueEntry
import com.searchai.app.ai.analysis.OcrAnalysisOutput
import com.searchai.app.ai.analysis.ParsedAiResponse
import com.searchai.app.ai.analysis.StructuredImageAnalysis
import com.searchai.app.domain.model.ExportFormat
import com.searchai.app.domain.model.SavedAnalysisPayload
import com.searchai.app.domain.model.SavedHistoryReport
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Serializable export envelope preserving original extracted dialogue text alongside optional user edits.
 */
@Serializable
data class ExportedDialogueRecord(
    @SerialName("dialogue_id")
    val dialogueId: String,
    @SerialName("character_id")
    val characterId: String,
    @SerialName("character_name")
    val characterName: String,
    @SerialName("original_text")
    val originalText: String,
    @SerialName("edited_text")
    val editedText: String? = null,
    val language: String,
    @SerialName("source_type")
    val sourceType: String,
    val confidence: Int,
    @SerialName("is_uncertain")
    val isUncertain: Boolean,
)

@Serializable
data class ExportedReportEnvelope(
    val app: String = "Search AI",
    val title: String,
    @SerialName("image_name")
    val imageName: String,
    @SerialName("analysis_date_epoch_ms")
    val analysisDateEpochMs: Long,
    @SerialName("image_width")
    val imageWidth: Int? = null,
    @SerialName("image_height")
    val imageHeight: Int? = null,
    @SerialName("image_size_bytes")
    val imageSizeBytes: Long? = null,
    @SerialName("model_identifier")
    val modelIdentifier: String? = null,
    @SerialName("backend_used")
    val backendUsed: String,
    val analysis: StructuredImageAnalysis? = null,
    val dialogues: List<ExportedDialogueRecord> = emptyList(),
    @SerialName("raw_ai_output")
    val rawAiOutput: String = "",
    @SerialName("ocr_text")
    val ocrText: String = "",
    @SerialName("ocr_languages")
    val ocrLanguages: List<String> = emptyList(),
    @SerialName("ocr_engine")
    val ocrEngine: String = "",
)

/**
 * Builds complete TXT, JSON, and Share-ready exports preserving original extracted dialogues,
 * character details, OCR output, and uncertainties.
 */
class ExportAnalysisUseCase {
    private val prettyJson = Json {
        prettyPrint = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun export(report: SavedHistoryReport, format: ExportFormat): String {
        return when (format) {
            ExportFormat.TXT -> buildTextExport(
                title = report.title,
                imageName = report.imageName,
                analysisDateEpochMs = report.analysisDateEpochMs,
                imageWidth = report.imageWidth,
                imageHeight = report.imageHeight,
                modelIdentifier = report.modelIdentifier,
                payload = report.payload,
            )
            ExportFormat.JSON -> buildJsonExport(
                title = report.title,
                imageName = report.imageName,
                analysisDateEpochMs = report.analysisDateEpochMs,
                imageWidth = report.imageWidth,
                imageHeight = report.imageHeight,
                imageSizeBytes = report.imageSize,
                modelIdentifier = report.modelIdentifier,
                payload = report.payload,
            )
        }
    }

    fun exportLiveSession(
        title: String,
        imageName: String,
        imageWidth: Int?,
        imageHeight: Int?,
        imageSizeBytes: Long?,
        modelIdentifier: String?,
        response: ParsedAiResponse?,
        ocrOutput: OcrAnalysisOutput?,
        editedDialogues: Map<String, String>,
        format: ExportFormat,
    ): String {
        val payload = SavedAnalysisPayload(
            structured = response?.structured,
            ocr = com.searchai.app.domain.model.SavedOcrPayload.fromOcrOutput(ocrOutput),
            rawAiOutput = response?.rawText.orEmpty(),
            backendUsed = response?.backendUsed ?: com.searchai.app.ai.engine.ExecutionBackend.CPU,
            inferenceDurationMs = response?.inferenceDurationMs ?: 0L,
            visionInputVerified = response?.visionInputVerified ?: false,
            editedDialogues = editedDialogues,
        )
        val now = System.currentTimeMillis()
        return when (format) {
            ExportFormat.TXT -> buildTextExport(
                title = title,
                imageName = imageName,
                analysisDateEpochMs = now,
                imageWidth = imageWidth,
                imageHeight = imageHeight,
                modelIdentifier = modelIdentifier,
                payload = payload,
            )
            ExportFormat.JSON -> buildJsonExport(
                title = title,
                imageName = imageName,
                analysisDateEpochMs = now,
                imageWidth = imageWidth,
                imageHeight = imageHeight,
                imageSizeBytes = imageSizeBytes,
                modelIdentifier = modelIdentifier,
                payload = payload,
            )
        }
    }

    fun buildSuggestedFileName(title: String, format: ExportFormat): String {
        val slug = title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(36)
            .ifBlank { "search_ai_report" }
        return "$slug.${format.extension}"
    }

    private fun buildJsonExport(
        title: String,
        imageName: String,
        analysisDateEpochMs: Long,
        imageWidth: Int?,
        imageHeight: Int?,
        imageSizeBytes: Long?,
        modelIdentifier: String?,
        payload: SavedAnalysisPayload,
    ): String {
        val dialogues = payload.structured?.dialogues.orEmpty().map { entry ->
            ExportedDialogueRecord(
                dialogueId = entry.dialogueId,
                characterId = entry.characterId,
                characterName = entry.characterName,
                originalText = entry.text,
                editedText = payload.editedDialogues[entry.dialogueId],
                language = entry.language,
                sourceType = entry.sourceType,
                confidence = entry.confidence,
                isUncertain = entry.isUncertain,
            )
        }
        val envelope = ExportedReportEnvelope(
            title = title,
            imageName = imageName,
            analysisDateEpochMs = analysisDateEpochMs,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            imageSizeBytes = imageSizeBytes,
            modelIdentifier = modelIdentifier,
            backendUsed = payload.backendUsed.name,
            analysis = payload.structured,
            dialogues = dialogues,
            rawAiOutput = payload.rawAiOutput,
            ocrText = payload.ocr?.rawText.orEmpty(),
            ocrLanguages = payload.ocr?.detectedLanguages.orEmpty(),
            ocrEngine = payload.ocr?.engineName.orEmpty(),
        )
        return prettyJson.encodeToString(envelope)
    }

    private fun buildTextExport(
        title: String,
        imageName: String,
        analysisDateEpochMs: Long,
        imageWidth: Int?,
        imageHeight: Int?,
        modelIdentifier: String?,
        payload: SavedAnalysisPayload,
    ): String = buildString {
        val formattedDate = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(analysisDateEpochMs))
        appendLine("Search AI Analysis Report")
        appendLine("=========================")
        appendLine("Title: $title")
        appendLine("Image: $imageName")
        if (imageWidth != null && imageHeight != null) {
            appendLine("Resolution: ${imageWidth} × ${imageHeight} px")
        }
        appendLine("Date: $formattedDate")
        if (!modelIdentifier.isNullOrBlank()) appendLine("Model: $modelIdentifier (${payload.backendUsed.name})")

        val s = payload.structured
        if (s != null) {
            appendLine("\n[Image Overview]")
            if (s.imageDescription.isNotBlank()) appendLine(s.imageDescription)
            if (s.mainSubject.isNotBlank()) appendLine("Main Subject: ${s.mainSubject}")
            if (s.artStyle.isNotBlank()) appendLine("Art Style: ${s.artStyle}")
            if (s.cameraPerspective.isNotBlank()) appendLine("Camera Perspective: ${s.cameraPerspective}")
            if (s.composition.isNotBlank()) appendLine("Composition: ${s.composition}")

            appendLine("\n[Objects & Scene]")
            if (s.objects.isNotEmpty()) appendLine("Objects: ${s.objects.joinToString(", ")}")
            if (s.foregroundObjects.isNotEmpty()) appendLine("Foreground Objects: ${s.foregroundObjects.joinToString(", ")}")
            if (s.backgroundObjects.isNotEmpty()) appendLine("Background Objects: ${s.backgroundObjects.joinToString(", ")}")
            if (s.scene.environment.isNotBlank()) appendLine("Environment: ${s.scene.environment}")
            if (s.scene.foreground.isNotBlank()) appendLine("Foreground: ${s.scene.foreground}")
            if (s.scene.background.isNotBlank()) appendLine("Background: ${s.scene.background}")

            if (s.characters.isNotEmpty()) {
                appendLine("\n[Characters (${s.characters.size})]")
                s.characters.forEach { appendCharacter(it) }
            }

            if (s.dialogues.isNotEmpty()) {
                appendLine("\n[Dialogues (Original Preserved)]")
                s.dialogues.forEach { entry ->
                    appendDialogue(entry, payload.editedDialogues[entry.dialogueId])
                }
            }

            if (s.colours.isNotEmpty() || s.lighting.isNotBlank()) {
                appendLine("\n[Colours & Lighting]")
                if (s.colours.isNotEmpty()) appendLine("Colours: ${s.colours.joinToString(", ")}")
                if (s.lighting.isNotBlank()) appendLine("Lighting: ${s.lighting}")
            }

            if (s.imageQuality.isNotBlank()) {
                appendLine("\n[Image Quality]")
                appendLine(s.imageQuality)
            }

            if (s.uncertainties.isNotEmpty()) {
                appendLine("\n[Uncertainty Notes]")
                s.uncertainties.forEach { appendLine("- $it") }
            }
        } else if (payload.rawAiOutput.isNotBlank()) {
            appendLine("\n[Raw AI Output]")
            appendLine(payload.rawAiOutput)
        }

        val ocr = payload.ocr
        if (ocr != null && ocr.rawText.isNotBlank()) {
            appendLine("\n[Local OCR (${ocr.engineName})]")
            if (ocr.detectedLanguages.isNotEmpty()) {
                appendLine("Languages: ${ocr.detectedLanguages.joinToString(", ")}")
            }
            appendLine(ocr.rawText)
        }
    }.trimEnd()

    private fun StringBuilder.appendCharacter(c: CharacterAnalysis) {
        appendLine("- ${c.characterId} | ${c.name} | Age group: ${c.ageGroup}")
        if (c.clothing.isNotEmpty()) appendLine("  Clothing: ${c.clothing.joinToString(", ")}")
        if (c.accessories.isNotEmpty()) appendLine("  Accessories: ${c.accessories.joinToString(", ")}")
        if (c.hairAppearance.isNotBlank()) appendLine("  Hair: ${c.hairAppearance}")
        if (c.facialExpression.isNotBlank()) appendLine("  Expression: ${c.facialExpression}")
        appendLine("  Estimated Emotion (AI Estimate): ${c.estimatedEmotion} (${c.emotionConfidence}%)")
        if (c.emotionEvidence.isNotBlank()) appendLine("  Evidence: ${c.emotionEvidence}")
        if (c.bodyPose.isNotBlank()) appendLine("  Pose: ${c.bodyPose}")
        if (c.headDirection.isNotBlank()) appendLine("  Head direction: ${c.headDirection}")
        if (c.gestures.isNotBlank()) appendLine("  Gestures: ${c.gestures}")
        if (c.position.isNotBlank()) appendLine("  Position: ${c.position}")
    }

    private fun StringBuilder.appendDialogue(entry: DialogueEntry, userEdit: String?) {
        val speaker = entry.characterName.ifBlank { entry.characterId.ifBlank { "Unattributed" } }
        appendLine("- [${entry.dialogueId}] $speaker (${entry.sourceType}, ${entry.confidence}%${if (entry.isUncertain) ", uncertain" else ""}):")
        appendLine("  Original: \"${entry.text}\"")
        if (!userEdit.isNullOrBlank() && userEdit != entry.text) {
            appendLine("  User Edit: \"$userEdit\"")
        }
    }
}
