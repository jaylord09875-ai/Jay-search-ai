package com.searchai.app.ai.analysis

import com.searchai.app.ai.engine.LiteRtLmEngine
import com.searchai.app.ai.prompt.ImageAnalysisPrompts
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * Dedicated engine for non-identifying visual character analysis (Module 2).
 *
 * Uses the local Gemma 4 E2B model via [LiteRtLmEngine]. Never identifies real people,
 * never invents names or exact ages, and defaults missing names to "Unknown Character".
 */
class CharacterAnalysisEngine(
    private val liteRtLmEngine: LiteRtLmEngine,
) {
    suspend fun analyzeCharacters(absoluteImagePath: String): Result<List<CharacterAnalysis>> {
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

        val buffer = StringBuilder()
        return try {
            liteRtLmEngine.generateWithImageStream(
                absoluteImagePath = imageFile.absolutePath,
                prompt = ImageAnalysisPrompts.CHARACTER_ANALYSIS_PROMPT,
                temperature = 0.1,
            ).collect { chunk -> buffer.append(chunk) }

            AnalysisResultParser.parseCharacters(buffer.toString())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
