package com.searchai.app.ai.analysis

import com.searchai.app.ai.engine.LiteRtLmEngine
import com.searchai.app.ai.prompt.ImageAnalysisPrompts
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * Dedicated engine for extracting visible dialogue from speech bubbles, dialogue boxes,
 * captions, subtitles, and character-associated text (Module 3).
 *
 * Optionally accepts local OCR output lines strictly as visual grounding hints.
 * Never fabricates unspoken dialogue.
 */
class DialogueAnalysisEngine(
    private val liteRtLmEngine: LiteRtLmEngine,
) {
    suspend fun extractDialogues(
        absoluteImagePath: String,
        ocrHintLines: List<String> = emptyList(),
        characterSummaries: List<String> = emptyList(),
    ): Result<List<DialogueEntry>> {
        if (!liteRtLmEngine.isReady()) {
            return Result.failure(IllegalStateException("Gemma 4 E2B is not loaded and ready."))
        }
        if (liteRtLmEngine.capabilityInfo?.supportsVision != true) {
            return Result.failure(
                UnsupportedOperationException("Loaded model does not report vision encoder support."),
            )
        }
        val imageFile = File(absoluteImagePath)
        if (!imageFile.exists() || imageFile.length() <= 0L) {
            return Result.failure(IllegalArgumentException("Prepared image file is missing or empty."))
        }

        val prompt = ImageAnalysisPrompts.buildDialogueExtractionPrompt(
            ocrHintLines = ocrHintLines,
            characterSummaries = characterSummaries,
        )
        val buffer = StringBuilder()
        return try {
            liteRtLmEngine.generateWithImageStream(
                absoluteImagePath = imageFile.absolutePath,
                prompt = prompt,
                temperature = 0.0,
            ).collect { chunk -> buffer.append(chunk) }

            AnalysisResultParser.parseDialogues(buffer.toString())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
