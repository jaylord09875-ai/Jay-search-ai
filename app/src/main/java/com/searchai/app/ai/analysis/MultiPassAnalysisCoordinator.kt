package com.searchai.app.ai.analysis

import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.ai.engine.LiteRtLmEngine
import com.searchai.app.ai.prompt.ImageAnalysisPrompts
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * Coordinates sequential 6-pass on-device image analysis using the existing Gemma 4 E2B
 * runtime ([LiteRtLmEngine]) while reusing the SAME prepared image file path across passes.
 *
 * Architectural notes:
 * - Each call to [LiteRtLmEngine.generateWithImageStream] creates and closes a fresh native
 *   `Conversation` inside `finally`, releasing KV cache memory between passes so limited-RAM
 *   phones (e.g. 6 GB RAM) never run passes concurrently.
 * - Pass 5 skips cleanly when Pass 3 finds zero distinguishable characters (saving compute).
 * - Pass 6 runs deterministic on-device validation (`AnalysisResultParser.validateAndNormalize`)
 *   to guarantee unique IDs, remove duplicates, verify character-dialogue links, and clamp scores.
 */
class MultiPassAnalysisCoordinator(
    private val liteRtLmEngine: LiteRtLmEngine,
    private val characterEngine: CharacterAnalysisEngine,
    private val dialogueEngine: DialogueAnalysisEngine,
    private val emotionEngine: EmotionAnalysisEngine,
) {
    /**
     * Executes sequential Passes 1..6 and streams live pass status updates to [onProgress].
     */
    suspend fun runMultiPass(
        absoluteImagePath: String,
        ocrHintLines: List<String> = emptyList(),
        onProgress: (List<AnalysisPassProgress>) -> Unit,
        onStreamChunk: (String) -> Unit = {},
    ): Result<ParsedAiResponse> {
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

        val passes = defaultPassPlan().toMutableList()
        val overallStart = System.currentTimeMillis()
        val rawTranscript = StringBuilder()
        val passWarnings = mutableListOf<String>()

        fun updatePass(
            index: Int,
            status: PassStatus,
            durationMs: Long = passes[index].durationMs,
            detail: String = passes[index].detail,
        ) {
            passes[index] = passes[index].copy(status = status, durationMs = durationMs, detail = detail)
            onProgress(passes.toList())
        }

        onProgress(passes.toList())

        var general = GeneralPassResult()
        var scene = ScenePassResult()
        var characters = emptyList<CharacterAnalysis>()
        var dialoguesPass = DialoguePassResult()
        var emotions = emptyList<EmotionEstimate>()

        // PASS 1: General Image Understanding
        updatePass(0, PassStatus.ACTIVE, detail = "Reading subject, style, lighting & composition…")
        val p1Start = System.currentTimeMillis()
        val p1Raw = try {
            collectStream(imageFile.absolutePath, ImageAnalysisPrompts.PASS_1_GENERAL_PROMPT, 0.2, onStreamChunk)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (oom: OutOfMemoryError) {
            updatePass(0, PassStatus.FAILED, System.currentTimeMillis() - p1Start, "Out of memory")
            return Result.failure(IllegalStateException("Out of memory during Pass 1. Try Reduced (Single Pass) mode.", oom))
        } catch (t: Throwable) {
            updatePass(0, PassStatus.FAILED, System.currentTimeMillis() - p1Start, t.message ?: "Failed")
            return Result.failure(t)
        }
        val p1Dur = (System.currentTimeMillis() - p1Start).coerceAtLeast(0L)
        rawTranscript.appendLine("=== PASS 1 (General) ===\n$p1Raw")
        AnalysisResultParser.parseGeneralPass(p1Raw).fold(
            onSuccess = {
                general = it
                updatePass(0, PassStatus.COMPLETED, p1Dur, "Done (${p1Dur} ms)")
            },
            onFailure = { err ->
                passWarnings.add("Pass 1 parse warning: ${err.message}")
                general = GeneralPassResult(imageDescription = p1Raw.take(600))
                updatePass(0, PassStatus.COMPLETED, p1Dur, "Raw text preserved")
            },
        )

        // PASS 2: Objects & Scene Analysis
        updatePass(1, PassStatus.ACTIVE, detail = "Identifying objects, foreground/background & actions…")
        val p2Start = System.currentTimeMillis()
        try {
            val p2Raw = collectStream(
                imageFile.absolutePath,
                ImageAnalysisPrompts.PASS_2_OBJECTS_SCENE_PROMPT,
                0.1,
                onStreamChunk,
            )
            val p2Dur = (System.currentTimeMillis() - p2Start).coerceAtLeast(0L)
            rawTranscript.appendLine("\n=== PASS 2 (Objects & Scene) ===\n$p2Raw")
            AnalysisResultParser.parseScenePass(p2Raw).fold(
                onSuccess = {
                    scene = it
                    updatePass(1, PassStatus.COMPLETED, p2Dur, "${it.objects.size} object(s) (${p2Dur} ms)")
                },
                onFailure = { err ->
                    passWarnings.add("Pass 2 parse warning: ${err.message}")
                    updatePass(1, PassStatus.FAILED, p2Dur, "Invalid JSON")
                },
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (oom: OutOfMemoryError) {
            updatePass(1, PassStatus.FAILED, System.currentTimeMillis() - p2Start, "Out of memory")
            passWarnings.add("Pass 2 stopped due to low memory; returning partial results.")
        } catch (t: Throwable) {
            updatePass(1, PassStatus.FAILED, System.currentTimeMillis() - p2Start, t.message ?: "Failed")
            passWarnings.add("Pass 2 failed: ${t.message}")
        }

        // PASS 3: Multi-Character Detection & Descriptions
        updatePass(2, PassStatus.ACTIVE, detail = "Separating visible characters…")
        val p3Start = System.currentTimeMillis()
        try {
            characterEngine.analyzeCharacters(imageFile.absolutePath).fold(
                onSuccess = { found ->
                    characters = found
                    val dur = (System.currentTimeMillis() - p3Start).coerceAtLeast(0L)
                    updatePass(2, PassStatus.COMPLETED, dur, "${found.size} character(s) (${dur} ms)")
                },
                onFailure = { err ->
                    val dur = (System.currentTimeMillis() - p3Start).coerceAtLeast(0L)
                    passWarnings.add("Pass 3 character warning: ${err.message}")
                    updatePass(2, PassStatus.FAILED, dur, "Skipped on error")
                },
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: OutOfMemoryError) {
            updatePass(2, PassStatus.FAILED, System.currentTimeMillis() - p3Start, "Out of memory")
            passWarnings.add("Pass 3 stopped due to low memory.")
        }

        val characterSummaries = characters.map { ch ->
            "${ch.characterId}: ${ch.name} (${ch.position.ifBlank { "position unspecified" }})"
        }

        // PASS 4: Dialogue & Visible Text Matching
        updatePass(3, PassStatus.ACTIVE, detail = "Extracting visible dialogue & speaker links…")
        val p4Start = System.currentTimeMillis()
        try {
            val p4Prompt = ImageAnalysisPrompts.buildDialogueExtractionPrompt(
                ocrHintLines = ocrHintLines,
                characterSummaries = characterSummaries,
            )
            val p4Raw = collectStream(imageFile.absolutePath, p4Prompt, 0.0, onStreamChunk)
            val dur = (System.currentTimeMillis() - p4Start).coerceAtLeast(0L)
            rawTranscript.appendLine("\n=== PASS 4 (Dialogue & Text) ===\n$p4Raw")
            AnalysisResultParser.parseDialoguePass(p4Raw).fold(
                onSuccess = { parsed ->
                    dialoguesPass = parsed
                    updatePass(3, PassStatus.COMPLETED, dur, "${parsed.dialogues.size} dialogue(s) (${dur} ms)")
                },
                onFailure = { err ->
                    passWarnings.add("Pass 4 parse warning: ${err.message}")
                    updatePass(3, PassStatus.FAILED, dur, "Invalid JSON")
                },
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: OutOfMemoryError) {
            updatePass(3, PassStatus.FAILED, System.currentTimeMillis() - p4Start, "Out of memory")
            passWarnings.add("Pass 4 stopped due to low memory.")
        } catch (t: Throwable) {
            updatePass(3, PassStatus.FAILED, System.currentTimeMillis() - p4Start, t.message ?: "Failed")
            passWarnings.add("Pass 4 failed: ${t.message}")
        }

        // PASS 5: Facial Expression Analysis (skipped cleanly when no characters detected)
        if (characters.isEmpty()) {
            updatePass(4, PassStatus.SKIPPED, 0L, "No visible characters detected")
        } else {
            updatePass(4, PassStatus.ACTIVE, detail = "Estimating visible expressions…")
            val p5Start = System.currentTimeMillis()
            try {
                emotionEngine.estimateEmotions(imageFile.absolutePath, characterSummaries).fold(
                    onSuccess = { est ->
                        emotions = est
                        val dur = (System.currentTimeMillis() - p5Start).coerceAtLeast(0L)
                        updatePass(4, PassStatus.COMPLETED, dur, "${est.size} estimate(s) (${dur} ms)")
                    },
                    onFailure = { err ->
                        val dur = (System.currentTimeMillis() - p5Start).coerceAtLeast(0L)
                        passWarnings.add("Pass 5 expression warning: ${err.message}")
                        updatePass(4, PassStatus.FAILED, dur, "Skipped on error")
                    },
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: OutOfMemoryError) {
                updatePass(4, PassStatus.FAILED, System.currentTimeMillis() - p5Start, "Out of memory")
                passWarnings.add("Pass 5 stopped due to low memory.")
            }
        }

        // PASS 6: Deterministic Merge, Consistency & Validation
        updatePass(5, PassStatus.ACTIVE, detail = "Validating IDs, links & confidence scores…")
        val p6Start = System.currentTimeMillis()
        val (merged, validationReport) = mergeAndValidatePasses(
            general = general,
            scene = scene,
            characters = characters,
            dialoguesPass = dialoguesPass,
            emotions = emotions,
            extraWarnings = passWarnings,
        )
        val p6Dur = (System.currentTimeMillis() - p6Start).coerceAtLeast(0L)
        updatePass(
            5,
            PassStatus.COMPLETED,
            p6Dur,
            if (validationReport.hasIssues) "${validationReport.warnings.size} note(s)" else "All checks passed",
        )

        val totalDuration = (System.currentTimeMillis() - overallStart).coerceAtLeast(0L)
        return Result.success(
            ParsedAiResponse(
                rawText = rawTranscript.toString().trim(),
                structured = merged,
                isValidJson = true,
                parseError = null,
                backendUsed = liteRtLmEngine.activeBackend ?: ExecutionBackend.CPU,
                inferenceDurationMs = totalDuration,
                visionInputVerified = true,
                executionMode = AnalysisExecutionMode.FULL_MULTI_PASS,
                validationReport = validationReport,
            ),
        )
    }

    private suspend fun collectStream(
        absoluteImagePath: String,
        prompt: String,
        temperature: Double,
        onChunk: (String) -> Unit,
    ): String {
        val builder = StringBuilder()
        liteRtLmEngine.generateWithImageStream(
            absoluteImagePath = absoluteImagePath,
            prompt = prompt,
            temperature = temperature,
        ).collect { chunk ->
            builder.append(chunk)
            onChunk(builder.toString())
        }
        return builder.toString().trim()
    }

    companion object {
        fun defaultPassPlan(): List<AnalysisPassProgress> = listOf(
            AnalysisPassProgress(1, "General Image Understanding"),
            AnalysisPassProgress(2, "Object & Scene Analysis"),
            AnalysisPassProgress(3, "Character Detection & Descriptions"),
            AnalysisPassProgress(4, "Dialogue & Visible Text Analysis"),
            AnalysisPassProgress(5, "Facial Expression Analysis"),
            AnalysisPassProgress(6, "Structured Report Validation"),
        )

        /**
         * Pure merge + Pass 6 validation helper covered directly by JVM unit tests.
         */
        fun mergeAndValidatePasses(
            general: GeneralPassResult,
            scene: ScenePassResult,
            characters: List<CharacterAnalysis>,
            dialoguesPass: DialoguePassResult,
            emotions: List<EmotionEstimate>,
            extraWarnings: List<String> = emptyList(),
        ): Pair<StructuredImageAnalysis, ValidationReport> {
            val emotionsById = emotions.associateBy { it.characterId }
            val mergedCharacters = characters.map { ch ->
                val est = emotionsById[ch.characterId]
                if (est != null) {
                    ch.copy(
                        facialExpression = est.expressionDescription.ifBlank { ch.facialExpression },
                        estimatedEmotion = est.label.displayName,
                        emotionConfidence = est.confidence,
                        emotionEvidence = est.visualEvidence.ifBlank { ch.emotionEvidence },
                        uncertaintyNotes = (ch.uncertaintyNotes + est.uncertaintyNotes).distinct(),
                    )
                } else {
                    ch
                }
            }

            val combinedUncertainties = (
                general.uncertainties +
                    scene.uncertainties +
                    dialoguesPass.uncertainties
                ).distinct()

            val combined = StructuredImageAnalysis(
                status = "success",
                imageDescription = general.imageDescription,
                mainSubject = general.mainSubject,
                secondarySubjects = general.secondarySubjects,
                objects = scene.objects,
                foregroundObjects = scene.foregroundObjects,
                backgroundObjects = scene.backgroundObjects,
                actionsAndGestures = scene.actionsAndGestures,
                characterCount = mergedCharacters.size,
                scene = scene.scene,
                characters = mergedCharacters,
                dialogues = dialoguesPass.dialogues,
                colours = general.colours,
                lighting = general.lighting,
                cameraPerspective = general.cameraPerspective,
                artStyle = general.artStyle,
                visibleText = dialoguesPass.visibleText,
                imageQuality = general.imageQuality,
                composition = general.composition,
                uncertainties = combinedUncertainties,
            )

            return AnalysisResultParser.validateAndNormalize(
                structured = combined,
                extraWarnings = extraWarnings,
            )
        }
    }
}
