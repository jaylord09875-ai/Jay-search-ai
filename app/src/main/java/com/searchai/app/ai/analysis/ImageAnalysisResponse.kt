package com.searchai.app.ai.analysis

import androidx.compose.runtime.Immutable
import com.searchai.app.ai.engine.ExecutionBackend
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Distinguishes data origin so users never confuse OCR output, AI interpretation, or unknown info (Module 7).
 */
@Serializable
enum class EvidenceSource(val label: String) {
    DIRECTLY_VISIBLE("Directly Visible"),
    OCR_EXTRACTED("OCR Original"),
    AI_INTERPRETATION("AI Estimate"),
    UNKNOWN("Unknown"),
}

/**
 * Qualitative confidence band for model self-estimates (never presented as calibrated probabilities).
 */
enum class ConfidenceLevel(val label: String) {
    HIGH("High (AI est.)"),
    MEDIUM("Moderate (AI est.)"),
    LOW("Low / Uncertain"),
    UNKNOWN("Not rated");

    companion object {
        fun fromScore(score: Int): ConfidenceLevel = when {
            score <= 0 -> UNKNOWN
            score < 50 -> LOW
            score < 80 -> MEDIUM
            else -> HIGH
        }
    }
}

/**
 * Execution mode for image analysis (Module 6 & Module 9).
 */
enum class AnalysisExecutionMode(val label: String) {
    FULL_MULTI_PASS("Multi-Pass (6 Passes)"),
    REDUCED_SINGLE_PASS("Reduced (Single Pass)"),
}

/**
 * Status of an individual pass inside sequential multi-pass analysis.
 */
enum class PassStatus {
    PENDING,
    ACTIVE,
    COMPLETED,
    SKIPPED,
    FAILED,
}

/**
 * Live progress entry for a single sequential analysis pass (Module 6 & 11).
 */
@Immutable
data class AnalysisPassProgress(
    val passNumber: Int,
    val title: String,
    val status: PassStatus = PassStatus.PENDING,
    val durationMs: Long = 0L,
    val detail: String = "",
)

/**
 * Allowed visible facial-expression estimate labels (Module 4).
 * Always presented as an AI estimate — never as a confirmed emotional state.
 */
@Serializable
enum class EmotionLabel(val displayName: String) {
    HAPPY("Happy"),
    SAD("Sad"),
    ANGRY("Angry"),
    SURPRISED("Surprised"),
    NEUTRAL("Neutral"),
    FEARFUL("Fearful"),
    UNCLEAR("Unclear");

    companion object {
        fun fromRaw(raw: String?): EmotionLabel {
            if (raw.isNullOrBlank()) return UNCLEAR
            return when (raw.trim().lowercase()) {
                "happy", "smiling", "joy", "cheerful" -> HAPPY
                "sad", "unhappy", "sorrowful" -> SAD
                "angry", "upset", "annoyed", "furious" -> ANGRY
                "surprised", "shocked", "astonished" -> SURPRISED
                "neutral", "calm", "blank" -> NEUTRAL
                "fearful", "scared", "afraid", "anxious" -> FEARFUL
                else -> UNCLEAR
            }
        }
    }
}

/**
 * Supported visible dialogue container types (Module 3).
 */
@Serializable
enum class DialogueSourceType(val displayName: String) {
    SPEECH_BUBBLE("Speech bubble"),
    DIALOGUE_BOX("Dialogue box"),
    CAPTION("Caption"),
    SUBTITLE("Subtitle"),
    OTHER_TEXT("Other text");

    companion object {
        fun fromRaw(raw: String?): DialogueSourceType {
            if (raw.isNullOrBlank()) return OTHER_TEXT
            val normalized = raw.trim().lowercase().replace('-', '_').replace(' ', '_')
            return when {
                normalized.contains("speech") || normalized.contains("bubble") -> SPEECH_BUBBLE
                normalized.contains("dialogue") && normalized.contains("box") -> DIALOGUE_BOX
                normalized.contains("caption") -> CAPTION
                normalized.contains("subtitle") -> SUBTITLE
                else -> OTHER_TEXT
            }
        }
    }
}

@Immutable
@Serializable
data class StructuredSceneInfo(
    val environment: String = "",
    val foreground: String = "",
    val background: String = "",
)

/**
 * Non-identifying visual character analysis record (Module 2).
 */
@Immutable
@Serializable
data class CharacterAnalysis(
    @SerialName("character_id")
    val characterId: String = "",
    val name: String = UNKNOWN_CHARACTER_NAME,
    @SerialName("age_group")
    val ageGroup: String = UNKNOWN_AGE_GROUP,
    val clothing: List<String> = emptyList(),
    val accessories: List<String> = emptyList(),
    @SerialName("hair_appearance")
    val hairAppearance: String = "",
    @SerialName("facial_expression")
    val facialExpression: String = "",
    @SerialName("estimated_emotion")
    val estimatedEmotion: String = EmotionLabel.UNCLEAR.displayName,
    @SerialName("emotion_confidence")
    val emotionConfidence: Int = 0,
    @SerialName("emotion_evidence")
    val emotionEvidence: String = "",
    @SerialName("body_pose")
    val bodyPose: String = "",
    @SerialName("head_direction")
    val headDirection: String = "",
    val gestures: String = "",
    val position: String = "",
    @SerialName("uncertainty_notes")
    val uncertaintyNotes: List<String> = emptyList(),
) {
    companion object {
        const val UNKNOWN_CHARACTER_NAME = "Unknown Character"
        const val UNKNOWN_AGE_GROUP = "Unknown"
    }
}

/**
 * Standalone emotion estimate record for the dedicated EmotionAnalysisEngine (Module 4).
 */
@Immutable
@Serializable
data class EmotionEstimate(
    @SerialName("character_id")
    val characterId: String = "",
    @SerialName("expression_description")
    val expressionDescription: String = "",
    val label: EmotionLabel = EmotionLabel.UNCLEAR,
    val confidence: Int = 0,
    @SerialName("visual_evidence")
    val visualEvidence: String = "",
    @SerialName("uncertainty_notes")
    val uncertaintyNotes: List<String> = emptyList(),
)

/**
 * Visible extracted dialogue entry (Module 3).
 * Never stores fabricated speech; uncertain lines and speaker links are flagged explicitly.
 */
@Immutable
@Serializable
data class DialogueEntry(
    @SerialName("dialogue_id")
    val dialogueId: String = "",
    @SerialName("character_id")
    val characterId: String = "",
    @SerialName("character_name")
    val characterName: String = "",
    val text: String = "",
    val language: String = "",
    @SerialName("source_type")
    val sourceType: String = DialogueSourceType.OTHER_TEXT.displayName,
    val confidence: Int = 0,
    @SerialName("is_uncertain")
    val isUncertain: Boolean = false,
    @SerialName("association_evidence")
    val associationEvidence: String = "",
)

/**
 * Validation diagnostics produced during Pass 6 normalization without inventing missing content (Module 8).
 */
@Immutable
@Serializable
data class ValidationReport(
    @SerialName("is_recovered")
    val isRecovered: Boolean = false,
    @SerialName("duplicate_characters_removed")
    val duplicateCharactersRemoved: Int = 0,
    @SerialName("duplicate_dialogues_removed")
    val duplicateDialoguesRemoved: Int = 0,
    @SerialName("orphaned_dialogue_refs_reset")
    val orphanedDialogueRefsReset: Int = 0,
    @SerialName("invalid_confidences_clamped")
    val invalidConfidencesClamped: Int = 0,
    val warnings: List<String> = emptyList(),
) {
    val hasIssues: Boolean
        get() = isRecovered ||
            duplicateCharactersRemoved > 0 ||
            duplicateDialoguesRemoved > 0 ||
            orphanedDialogueRefsReset > 0 ||
            invalidConfidencesClamped > 0 ||
            warnings.isNotEmpty()
}

/**
 * Complete validated Step 5/7 structured JSON output schema.
 * All new Step 7 fields carry safe defaults so Step 6 Room JSON payloads remain 100% readable.
 */
@Immutable
@Serializable
data class StructuredImageAnalysis(
    val status: String = "",
    @SerialName("image_description")
    val imageDescription: String = "",
    @SerialName("main_subject")
    val mainSubject: String = "",
    @SerialName("secondary_subjects")
    val secondarySubjects: List<String> = emptyList(),
    val objects: List<String> = emptyList(),
    @SerialName("foreground_objects")
    val foregroundObjects: List<String> = emptyList(),
    @SerialName("background_objects")
    val backgroundObjects: List<String> = emptyList(),
    @SerialName("actions_and_gestures")
    val actionsAndGestures: List<String> = emptyList(),
    @SerialName("character_count")
    val characterCount: Int = 0,
    val scene: StructuredSceneInfo = StructuredSceneInfo(),
    val characters: List<CharacterAnalysis> = emptyList(),
    val dialogues: List<DialogueEntry> = emptyList(),
    val colours: List<String> = emptyList(),
    val lighting: String = "",
    @SerialName("camera_perspective")
    val cameraPerspective: String = "",
    @SerialName("art_style")
    val artStyle: String = "",
    @SerialName("visible_text")
    val visibleText: List<String> = emptyList(),
    @SerialName("image_quality")
    val imageQuality: String = "",
    val composition: String = "",
    val uncertainties: List<String> = emptyList(),
    @SerialName("confidence_notes")
    val confidenceNotes: List<String> = emptyList(),
    @SerialName("validation_report")
    val validationReport: ValidationReport? = null,
)

/**
 * Local OCR text block (kept strictly separate from AI-generated descriptions).
 */
@Immutable
data class OcrTextBlock(
    val text: String,
    val language: String,
    val script: String,
    val boundingBoxLabel: String? = null,
    val isUncertain: Boolean = false,
    val uncertaintyReason: String? = null,
    val sortTop: Int = 0,
    val sortLeft: Int = 0,
)

/**
 * Complete output from the on-device offline OCR engine (Module 5).
 */
@Immutable
data class OcrAnalysisOutput(
    val rawText: String,
    val blocks: List<OcrTextBlock>,
    val detectedLanguages: List<String>,
    val engineName: String,
    val durationMs: Long,
    val supportedScripts: List<String> = listOf("Latin", "Devanagari"),
    val duplicatesRemoved: Int = 0,
)

/**
 * Full outcome of a real local multimodal inference call (single-pass or multi-pass).
 */
@Immutable
data class ParsedAiResponse(
    val rawText: String,
    val structured: StructuredImageAnalysis?,
    val isValidJson: Boolean,
    val parseError: String? = null,
    val backendUsed: ExecutionBackend,
    val inferenceDurationMs: Long,
    val visionInputVerified: Boolean,
    val executionMode: AnalysisExecutionMode = AnalysisExecutionMode.REDUCED_SINGLE_PASS,
    val validationReport: ValidationReport? = structured?.validationReport,
)

/**
 * Backward-compatible alias delegating to [AnalysisResultParser].
 */
object AiResponseParser {
    fun parse(
        rawText: String,
        backendUsed: ExecutionBackend,
        inferenceDurationMs: Long,
        visionInputVerified: Boolean,
    ): ParsedAiResponse = AnalysisResultParser.parseFullAnalysis(
        rawText = rawText,
        backendUsed = backendUsed,
        inferenceDurationMs = inferenceDurationMs,
        visionInputVerified = visionInputVerified,
    )

    fun extractJsonObject(rawText: String): String? = AnalysisResultParser.extractJsonObject(rawText)
}
