package com.searchai.app.ai.analysis

import com.searchai.app.ai.engine.LiteRtLmEngine
import com.searchai.app.ai.prompt.ImageAnalysisPrompts
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * Dedicated engine for estimating visible facial expressions (Module 5).
 *
 * Allowed labels: Happy, Sad, Angry, Surprised, Neutral, Fearful, Unclear.
 * Results are always framed as visual AI estimates — never confirmed emotional states.
 */
class EmotionAnalysisEngine(
    private val liteRtLmEngine: LiteRtLmEngine,
) {
    suspend fun estimateEmotions(
        absoluteImagePath: String,
        characterSummaries: List<String> = emptyList(),
    ): Result<List<EmotionEstimate>> {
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

        val prompt = ImageAnalysisPrompts.buildEmotionAnalysisPrompt(characterSummaries)
        val buffer = StringBuilder()
        return try {
            liteRtLmEngine.generateWithImageStream(
                absoluteImagePath = imageFile.absolutePath,
                prompt = prompt,
                temperature = 0.0,
            ).collect { chunk -> buffer.append(chunk) }

            AnalysisResultParser.parseEmotions(buffer.toString())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
