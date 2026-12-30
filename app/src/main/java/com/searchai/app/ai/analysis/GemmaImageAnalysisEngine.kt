package com.searchai.app.ai.analysis

import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.ai.engine.LiteRtLmEngine
import com.searchai.app.ai.prompt.AnalysisPromptId
import com.searchai.app.ai.prompt.ImageAnalysisPrompts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.onEach
import java.io.File

/**
 * Real on-device image analysis implementation bridging a prepared local image file
 * and [LiteRtLmEngine]. Produces zero fake or cloud responses.
 */
class GemmaImageAnalysisEngine(
    private val liteRtLmEngine: LiteRtLmEngine,
) : ImageAnalysisEngine {
    override suspend fun analyze(request: AnalysisRequest): AnalysisResult {
        if (!liteRtLmEngine.isReady()) {
            return AnalysisResult.Failed(
                requestId = request.requestId,
                errorMessage = "Gemma 4 E2B is not loaded and ready.",
            )
        }
        if (liteRtLmEngine.capabilityInfo?.supportsVision != true) {
            return AnalysisResult.NotSupported(
                requestId = request.requestId,
                reason = "Loaded model does not report vision input support.",
            )
        }

        val imagePath = request.imageUri.removePrefix("file://")
        val imageFile = File(imagePath)
        if (!imageFile.exists() || imageFile.length() <= 0L) {
            return AnalysisResult.Failed(
                requestId = request.requestId,
                errorMessage = "Prepared image file is missing or unreadable.",
            )
        }

        val prompt = request.prompt
            ?: ImageAnalysisPrompts.getPromptOrNull(AnalysisPromptId.GENERAL_IMAGE_UNDERSTANDING)
            ?: ImageAnalysisPrompts.GENERAL_IMAGE_UNDERSTANDING_JSON_PROMPT

        val startTime = System.currentTimeMillis()
        val builder = StringBuilder()

        return try {
            liteRtLmEngine.generateWithImageStream(
                absoluteImagePath = imageFile.absolutePath,
                prompt = prompt,
                temperature = liteRtLmEngine.activeConfiguration?.temperature?.toDouble() ?: 0.2,
            ).collect { chunk ->
                builder.append(chunk)
            }

            val raw = builder.toString().trim()
            val duration = (System.currentTimeMillis() - startTime).coerceAtLeast(0L)
            val parsed = AiResponseParser.parse(
                rawText = raw,
                backendUsed = liteRtLmEngine.activeBackend ?: ExecutionBackend.CPU,
                inferenceDurationMs = duration,
                visionInputVerified = true,
            )

            AnalysisResult.Completed(
                requestId = request.requestId,
                summary = parsed.structured?.imageDescription?.ifBlank { raw } ?: raw,
                labels = parsed.structured?.objects.orEmpty(),
                rawOutput = raw,
                modelId = liteRtLmEngine.activeConfiguration?.modelId ?: "gemma-4-E2B-it",
                inferenceDurationMs = duration,
                completedAtEpochMs = System.currentTimeMillis(),
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            AnalysisResult.Failed(
                requestId = request.requestId,
                errorMessage = t.message ?: "Local multimodal inference failed.",
            )
        }
    }

    /**
     * Streams chunks live into UI while producing a final [ParsedAiResponse].
     */
    suspend fun analyzeStreaming(
        absoluteImagePath: String,
        prompt: String,
        onChunk: (accumulatedText: String) -> Unit,
    ): Result<ParsedAiResponse> {
        val imageFile = File(absoluteImagePath)
        if (!imageFile.exists() || imageFile.length() <= 0L) {
            return Result.failure(IllegalArgumentException("Prepared image file is missing or empty."))
        }
        val startTime = System.currentTimeMillis()
        val builder = StringBuilder()
        return try {
            liteRtLmEngine.generateWithImageStream(
                absoluteImagePath = imageFile.absolutePath,
                prompt = prompt,
                temperature = liteRtLmEngine.activeConfiguration?.temperature?.toDouble() ?: 0.2,
            ).onEach { chunk ->
                builder.append(chunk)
                onChunk(builder.toString())
            }.collect { }

            val raw = builder.toString().trim()
            val duration = (System.currentTimeMillis() - startTime).coerceAtLeast(0L)
            Result.success(
                AiResponseParser.parse(
                    rawText = raw,
                    backendUsed = liteRtLmEngine.activeBackend ?: ExecutionBackend.CPU,
                    inferenceDurationMs = duration,
                    visionInputVerified = liteRtLmEngine.capabilityInfo?.supportsVision == true,
                ),
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
