package com.searchai.app.ui.screens

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.searchai.app.ai.analysis.AnalysisExecutionMode
import com.searchai.app.ai.analysis.AnalysisPassProgress
import com.searchai.app.ai.analysis.CharacterAnalysisEngine
import com.searchai.app.ai.analysis.DialogueAnalysisEngine
import com.searchai.app.ai.analysis.DialogueEntry
import com.searchai.app.ai.analysis.EmotionAnalysisEngine
import com.searchai.app.ai.analysis.GemmaImageAnalysisEngine
import com.searchai.app.ai.analysis.MultiPassAnalysisCoordinator
import com.searchai.app.ai.analysis.OCRAnalysisEngine
import com.searchai.app.ai.analysis.OcrAnalysisOutput
import com.searchai.app.ai.analysis.ParsedAiResponse
import com.searchai.app.ai.compatibility.DeviceCompatibilityChecker
import com.searchai.app.ai.compatibility.DeviceCompatibilityReport
import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.ai.engine.LiteRtLmEngine
import com.searchai.app.ai.engine.LocalEngineStatus
import com.searchai.app.ai.engine.ModelCapabilityInfo
import com.searchai.app.ai.engine.ModelConfiguration
import com.searchai.app.ai.model.ModelDownloadProgress
import com.searchai.app.ai.model.ModelManager
import com.searchai.app.ai.model.ModelStatus
import com.searchai.app.ai.model.OfficialGemmaModelSpec
import com.searchai.app.ai.prompt.AnalysisPromptId
import com.searchai.app.ai.prompt.ImageAnalysisPrompts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Confirmation dialog types for high-impact model actions.
 */
enum class ModelConfirmDialog {
    NONE,
    CONFIRM_DOWNLOAD,
    CONFIRM_DELETE,
}

/**
 * Complete live UI state for Gemma 4 E2B management, device compatibility, local OCR, and Step 5/7 analysis.
 */
@Immutable
data class LocalAiUiState(
    val modelName: String = OfficialGemmaModelSpec.MODEL_DISPLAY_NAME,
    val runtimeName: String = "${OfficialGemmaModelSpec.RUNTIME_NAME} ${OfficialGemmaModelSpec.RUNTIME_VERSION}",
    val artifactFileName: String = OfficialGemmaModelSpec.ARTIFACT_FILE_NAME,
    val modelStatus: ModelStatus = ModelStatus.NOT_INSTALLED,
    val downloadProgress: ModelDownloadProgress = ModelDownloadProgress(),
    val installedModelPath: String? = null,
    val activeBackend: ExecutionBackend? = null,
    val activeVisionBackend: ExecutionBackend? = null,
    val capabilities: ModelCapabilityInfo? = null,
    val compatibility: DeviceCompatibilityReport? = null,
    val preferredBackend: ExecutionBackend = ExecutionBackend.CPU,
    val analysisMode: AnalysisExecutionMode = AnalysisExecutionMode.REDUCED_SINGLE_PASS,
    val passProgress: List<AnalysisPassProgress> = MultiPassAnalysisCoordinator.defaultPassPlan(),
    val streamingText: String = "",
    val lastImageResponse: ParsedAiResponse? = null,
    val ocrOutput: OcrAnalysisOutput? = null,
    val isRunningOcr: Boolean = false,
    val ocrErrorMessage: String? = null,
    val editedDialogues: Map<String, String> = emptyMap(),
    val editingDialogue: DialogueEntry? = null,
    val lastTextTestOutput: String = "",
    val lastTextTestDurationMs: Long? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val confirmDialog: ModelConfirmDialog = ModelConfirmDialog.NONE,
) {
    val isModelReady: Boolean
        get() = modelStatus == ModelStatus.READY

    val isRunningInference: Boolean
        get() = modelStatus == ModelStatus.RUNNING

    val isDownloading: Boolean
        get() = modelStatus == ModelStatus.DOWNLOADING

    val isInstalledOrLoaded: Boolean
        get() = modelStatus in setOf(
            ModelStatus.INSTALLED,
            ModelStatus.LOADING,
            ModelStatus.READY,
            ModelStatus.RUNNING,
        )

    fun toLocalEngineStatus(): LocalEngineStatus = when (modelStatus) {
        ModelStatus.READY, ModelStatus.RUNNING -> LocalEngineStatus.READY
        ModelStatus.LOADING, ModelStatus.VERIFYING -> LocalEngineStatus.INITIALIZING
        ModelStatus.ERROR -> LocalEngineStatus.ERROR
        ModelStatus.NOT_INSTALLED, ModelStatus.DOWNLOADING, ModelStatus.INSTALLED ->
            LocalEngineStatus.NOT_INITIALIZED
    }
}

/**
 * Owns the real [ModelManager], [DeviceCompatibilityChecker], [LiteRtLmEngine],
 * [GemmaImageAnalysisEngine], [CharacterAnalysisEngine], [DialogueAnalysisEngine],
 * [EmotionAnalysisEngine], [MultiPassAnalysisCoordinator], and offline [OCRAnalysisEngine].
 */
class LocalAiViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val compatibilityChecker = DeviceCompatibilityChecker(application)
    private val modelManager = ModelManager(application, compatibilityChecker)
    private val engine = LiteRtLmEngine(cacheDirPath = modelManager.runtimeCacheDirectory.absolutePath)
    private val imageAnalysisEngine = GemmaImageAnalysisEngine(engine)
    private val characterAnalysisEngine = CharacterAnalysisEngine(engine)
    private val dialogueAnalysisEngine = DialogueAnalysisEngine(engine)
    private val emotionAnalysisEngine = EmotionAnalysisEngine(engine)
    private val multiPassCoordinator = MultiPassAnalysisCoordinator(
        liteRtLmEngine = engine,
        characterEngine = characterAnalysisEngine,
        dialogueEngine = dialogueAnalysisEngine,
        emotionEngine = emotionAnalysisEngine,
    )
    private val ocrAnalysisEngine = OCRAnalysisEngine()

    private val _uiState = MutableStateFlow(LocalAiUiState())
    val uiState: StateFlow<LocalAiUiState> = _uiState.asStateFlow()

    private var downloadJob: Job? = null
    private var loadJob: Job? = null
    private var inferenceJob: Job? = null
    private var ocrJob: Job? = null

    init {
        refreshEnvironmentStatus()
    }

    /**
     * Checks actual model installation/verification state and device compatibility.
     */
    fun refreshEnvironmentStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            val report = compatibilityChecker.evaluate()
            val installedPath = modelManager.getInstalledModelPathOrNull()
            val partialBytes = modelManager.getPartialDownloadedBytes()
            val currentStatus = _uiState.value.modelStatus

            val resolvedStatus = when {
                currentStatus in setOf(
                    ModelStatus.DOWNLOADING,
                    ModelStatus.VERIFYING,
                    ModelStatus.LOADING,
                    ModelStatus.READY,
                    ModelStatus.RUNNING,
                ) -> currentStatus
                installedPath != null -> ModelStatus.INSTALLED
                else -> ModelStatus.NOT_INSTALLED
            }

            val caps = if (installedPath != null && _uiState.value.capabilities == null) {
                engine.inspectModel(installedPath).getOrNull()
            } else {
                _uiState.value.capabilities
            }

            _uiState.update { state ->
                state.copy(
                    compatibility = report,
                    installedModelPath = installedPath,
                    modelStatus = resolvedStatus,
                    capabilities = caps,
                    preferredBackend = if (state.activeBackend != null) {
                        state.activeBackend
                    } else {
                        report.recommendedBackend
                    },
                    downloadProgress = if (installedPath != null) {
                        ModelDownloadProgress(
                            downloadedBytes = OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES,
                            totalBytes = OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES,
                            isPaused = false,
                        )
                    } else {
                        ModelDownloadProgress(
                            downloadedBytes = partialBytes,
                            totalBytes = OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES,
                            isPaused = partialBytes > 0L,
                        )
                    },
                )
            }
        }
    }

    fun requestDownloadConfirmation() {
        _uiState.update { it.copy(confirmDialog = ModelConfirmDialog.CONFIRM_DOWNLOAD) }
    }

    fun requestDeleteConfirmation() {
        _uiState.update { it.copy(confirmDialog = ModelConfirmDialog.CONFIRM_DELETE) }
    }

    fun dismissConfirmDialog() {
        _uiState.update { it.copy(confirmDialog = ModelConfirmDialog.NONE) }
    }

    fun startOrResumeDownload() {
        _uiState.update { it.copy(confirmDialog = ModelConfirmDialog.NONE, errorMessage = null) }
        if (downloadJob?.isActive == true) return

        downloadJob = viewModelScope.launch {
            val result = modelManager.downloadAndVerify(
                onStatusChanged = { newStatus ->
                    _uiState.update { it.copy(modelStatus = newStatus) }
                },
                onProgress = { progress ->
                    _uiState.update { it.copy(downloadProgress = progress) }
                },
            )

            result.fold(
                onSuccess = { file ->
                    val caps = engine.inspectModel(file.absolutePath).getOrNull()
                    _uiState.update {
                        it.copy(
                            modelStatus = ModelStatus.INSTALLED,
                            installedModelPath = file.absolutePath,
                            capabilities = caps,
                            errorMessage = null,
                            infoMessage = "Gemma 4 E2B downloaded and SHA-256 verified.",
                        )
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) {
                        _uiState.update {
                            it.copy(
                                modelStatus = ModelStatus.NOT_INSTALLED,
                                infoMessage = "Download paused.",
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                modelStatus = ModelStatus.ERROR,
                                errorMessage = error.message ?: "Model download failed.",
                            )
                        }
                    }
                },
            )
        }
    }

    fun pauseDownload() {
        if (downloadJob?.isActive == true) {
            downloadJob?.cancel()
            _uiState.update {
                it.copy(
                    modelStatus = ModelStatus.NOT_INSTALLED,
                    downloadProgress = it.downloadProgress.copy(isPaused = true),
                    infoMessage = "Download paused. Resume anytime to continue.",
                )
            }
        }
    }

    fun verifyInstalledModel() {
        viewModelScope.launch {
            _uiState.update { it.copy(modelStatus = ModelStatus.VERIFYING, errorMessage = null) }
            val result = modelManager.verifyInstalledFile()
            result.fold(
                onSuccess = { ok ->
                    if (ok) {
                        _uiState.update {
                            it.copy(
                                modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.INSTALLED,
                                infoMessage = "SHA-256 integrity check passed.",
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                modelStatus = ModelStatus.NOT_INSTALLED,
                                installedModelPath = null,
                                infoMessage = "Model file is not installed.",
                            )
                        }
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            modelStatus = ModelStatus.ERROR,
                            errorMessage = err.message ?: "Integrity verification failed.",
                        )
                    }
                },
            )
        }
    }

    fun setPreferredBackend(backend: ExecutionBackend) {
        if (backend == ExecutionBackend.CPU || backend == ExecutionBackend.GPU) {
            _uiState.update { it.copy(preferredBackend = backend) }
        }
    }

    fun loadModel() {
        if (loadJob?.isActive == true || engine.isReady()) return

        loadJob = viewModelScope.launch {
            val report = withContext(Dispatchers.IO) { compatibilityChecker.evaluate() }
            val modelPath = withContext(Dispatchers.IO) { modelManager.getInstalledModelPathOrNull() }
            if (modelPath == null) {
                _uiState.update {
                    it.copy(
                        compatibility = report,
                        modelStatus = ModelStatus.NOT_INSTALLED,
                        errorMessage = "Gemma 4 E2B is not installed and verified yet.",
                    )
                }
                return@launch
            }
            if (!report.hasRequiredAbi) {
                _uiState.update {
                    it.copy(
                        compatibility = report,
                        modelStatus = ModelStatus.ERROR,
                        errorMessage = "Unsupported CPU architecture for LiteRT-LM.",
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(
                    compatibility = report,
                    modelStatus = ModelStatus.LOADING,
                    errorMessage = null,
                )
            }

            val requestedBackend = _uiState.value.preferredBackend
            val config = ModelConfiguration(
                modelId = OfficialGemmaModelSpec.MODEL_ID,
                modelDisplayName = OfficialGemmaModelSpec.MODEL_DISPLAY_NAME,
                modelPath = modelPath,
                maxOutputTokens = 512,
                temperature = 0.2f,
                preferredBackend = requestedBackend,
            )

            val initStatus = engine.initialize(config)
            if (initStatus == LocalEngineStatus.READY) {
                _uiState.update {
                    it.copy(
                        modelStatus = ModelStatus.READY,
                        activeBackend = engine.activeBackend,
                        activeVisionBackend = engine.activeVisionBackend,
                        capabilities = engine.capabilityInfo,
                        errorMessage = null,
                        infoMessage = "Model loaded on ${engine.activeBackend?.name ?: "CPU"}.",
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        modelStatus = ModelStatus.ERROR,
                        activeBackend = null,
                        activeVisionBackend = null,
                        errorMessage = engine.lastError ?: "Failed to load Gemma 4 E2B.",
                    )
                }
            }
        }
    }

    fun unloadModel() {
        inferenceJob?.cancel()
        loadJob?.cancel()
        viewModelScope.launch {
            engine.release()
            val installed = withContext(Dispatchers.IO) { modelManager.isModelInstalledAndVerified() }
            _uiState.update {
                it.copy(
                    modelStatus = if (installed) ModelStatus.INSTALLED else ModelStatus.NOT_INSTALLED,
                    activeBackend = null,
                    activeVisionBackend = null,
                    infoMessage = "Model unloaded and native memory released.",
                )
            }
        }
    }

    fun confirmDeleteModel() {
        _uiState.update { it.copy(confirmDialog = ModelConfirmDialog.NONE) }
        downloadJob?.cancel()
        inferenceJob?.cancel()
        loadJob?.cancel()
        viewModelScope.launch {
            engine.release()
            val result = modelManager.deleteModelFiles()
            result.fold(
                onSuccess = {
                    val report = withContext(Dispatchers.IO) { compatibilityChecker.evaluate() }
                    _uiState.update {
                        it.copy(
                            modelStatus = ModelStatus.NOT_INSTALLED,
                            installedModelPath = null,
                            activeBackend = null,
                            activeVisionBackend = null,
                            capabilities = null,
                            compatibility = report,
                            downloadProgress = ModelDownloadProgress(),
                            lastImageResponse = null,
                            streamingText = "",
                            infoMessage = "Downloaded model deleted from device storage.",
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            modelStatus = ModelStatus.ERROR,
                            errorMessage = error.message ?: "Failed to delete model files.",
                        )
                    }
                },
            )
        }
    }

    /**
     * Runs a real local text-only diagnostic prompt on the loaded Gemma 4 E2B model.
     */
    fun runTextTest(prompt: String = "Reply in one short sentence confirming you are running locally.") {
        if (!engine.isReady()) {
            _uiState.update { it.copy(errorMessage = "Load Gemma 4 E2B before running inference.") }
            return
        }
        if (inferenceJob?.isActive == true) return

        inferenceJob = viewModelScope.launch {
            val start = System.currentTimeMillis()
            val buffer = StringBuilder()
            _uiState.update {
                it.copy(
                    modelStatus = ModelStatus.RUNNING,
                    lastTextTestOutput = "",
                    lastTextTestDurationMs = null,
                    errorMessage = null,
                )
            }
            try {
                engine.generateTextStream(prompt = prompt).collect { chunk ->
                    buffer.append(chunk)
                    _uiState.update { it.copy(lastTextTestOutput = buffer.toString()) }
                }
                val duration = (System.currentTimeMillis() - start).coerceAtLeast(0L)
                _uiState.update {
                    it.copy(
                        modelStatus = ModelStatus.READY,
                        lastTextTestDurationMs = duration,
                        infoMessage = "Local text test completed in ${duration} ms.",
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.INSTALLED,
                        infoMessage = "Inference cancelled.",
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.ERROR,
                        errorMessage = t.message ?: "Text inference failed.",
                    )
                }
            }
        }
    }

    /**
     * Executes real multimodal image understanding using the prepared Step 3 image file.
     */
    fun runImageUnderstanding(preparedImagePath: String?) {
        if (preparedImagePath.isNullOrBlank()) {
            _uiState.update { it.copy(errorMessage = "Select and prepare a valid image first.") }
            return
        }
        if (!engine.isReady()) {
            _uiState.update { it.copy(errorMessage = "Load Gemma 4 E2B before analysing an image.") }
            return
        }
        if (inferenceJob?.isActive == true) return

        val prompt = ImageAnalysisPrompts.getPromptOrNull(
            AnalysisPromptId.GENERAL_IMAGE_UNDERSTANDING,
            preferJsonOutput = true,
        ) ?: ImageAnalysisPrompts.GENERAL_IMAGE_UNDERSTANDING_PROMPT

        inferenceJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    modelStatus = ModelStatus.RUNNING,
                    streamingText = "",
                    lastImageResponse = null,
                    errorMessage = null,
                )
            }
            try {
                val result = imageAnalysisEngine.analyzeStreaming(
                    absoluteImagePath = preparedImagePath,
                    prompt = prompt,
                    onChunk = { accumulated ->
                        _uiState.update { it.copy(streamingText = accumulated) }
                    },
                )
                result.fold(
                    onSuccess = { parsed ->
                        _uiState.update {
                            it.copy(
                                modelStatus = ModelStatus.READY,
                                lastImageResponse = parsed,
                                streamingText = parsed.rawText,
                                infoMessage = "Local analysis finished in ${parsed.inferenceDurationMs} ms.",
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.ERROR,
                                errorMessage = error.message ?: "Image inference failed.",
                            )
                        }
                    },
                )
            } catch (_: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.ERROR,
                        errorMessage = "Insufficient memory for image analysis. Close background apps and retry.",
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.INSTALLED,
                        infoMessage = "Image analysis cancelled.",
                    )
                }
            }
        }
    }

    fun setAnalysisMode(mode: AnalysisExecutionMode) {
        val compat = compatibilityChecker.evaluate()
        if (mode == AnalysisExecutionMode.FULL_MULTI_PASS && !compat.supportsMultiPass) {
            _uiState.update {
                it.copy(
                    compatibility = compat,
                    analysisMode = AnalysisExecutionMode.REDUCED_SINGLE_PASS,
                    infoMessage = "Low available RAM detected — keeping Reduced (Single Pass) mode for stability.",
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                compatibility = compat,
                analysisMode = mode,
                passProgress = MultiPassAnalysisCoordinator.defaultPassPlan(),
            )
        }
    }

    /**
     * Runs either sequential 6-pass analysis (when RAM allows) or falls back safely to reduced single-pass.
     * Reuses the same prepared image file path across passes; prevents duplicate concurrent requests.
     */
    fun runSelectedAnalysisPipeline(preparedImagePath: String?) {
        if (preparedImagePath.isNullOrBlank()) {
            _uiState.update { it.copy(errorMessage = "Select and prepare a valid image first.") }
            return
        }
        if (!engine.isReady()) {
            _uiState.update { it.copy(errorMessage = "Load Gemma 4 E2B before analysing an image.") }
            return
        }
        if (inferenceJob?.isActive == true) {
            _uiState.update { it.copy(infoMessage = "An analysis is already running.") }
            return
        }

        val compat = compatibilityChecker.evaluate()
        val requested = _uiState.value.analysisMode
        val effectiveMode = if (requested == AnalysisExecutionMode.FULL_MULTI_PASS && !compat.supportsMultiPass) {
            _uiState.update {
                it.copy(
                    compatibility = compat,
                    analysisMode = AnalysisExecutionMode.REDUCED_SINGLE_PASS,
                    infoMessage = "Limited free RAM — using Reduced (Single Pass) mode safely.",
                )
            }
            AnalysisExecutionMode.REDUCED_SINGLE_PASS
        } else {
            requested
        }

        if (effectiveMode == AnalysisExecutionMode.REDUCED_SINGLE_PASS) {
            runImageUnderstanding(preparedImagePath)
            return
        }

        val ocrHints = _uiState.value.ocrOutput?.blocks?.map { it.text }.orEmpty()
        inferenceJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    modelStatus = ModelStatus.RUNNING,
                    streamingText = "",
                    lastImageResponse = null,
                    errorMessage = null,
                    passProgress = MultiPassAnalysisCoordinator.defaultPassPlan(),
                )
            }
            try {
                val result = multiPassCoordinator.runMultiPass(
                    absoluteImagePath = preparedImagePath,
                    ocrHintLines = ocrHints,
                    onProgress = { progressList ->
                        _uiState.update { it.copy(passProgress = progressList) }
                    },
                    onStreamChunk = { chunk ->
                        _uiState.update { it.copy(streamingText = chunk) }
                    },
                )
                result.fold(
                    onSuccess = { parsed ->
                        _uiState.update {
                            it.copy(
                                modelStatus = ModelStatus.READY,
                                lastImageResponse = parsed,
                                streamingText = parsed.rawText,
                                infoMessage = "6-pass local analysis completed in ${parsed.inferenceDurationMs} ms.",
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.ERROR,
                                errorMessage = error.message ?: "Multi-pass analysis failed.",
                            )
                        }
                    },
                )
            } catch (_: OutOfMemoryError) {
                _uiState.update {
                    it.copy(
                        modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.ERROR,
                        analysisMode = AnalysisExecutionMode.REDUCED_SINGLE_PASS,
                        errorMessage = "Out of memory during multi-pass analysis. Switched to Reduced mode.",
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.INSTALLED,
                        infoMessage = "Multi-pass analysis cancelled.",
                    )
                }
            }
        }
    }

    /**
     * Executes the existing Step 5/7 Gemma + offline OCR engines for ONE image inside a sequential batch.
     * Guarantees zero duplicate model instances in RAM.
     */
    suspend fun analyzeSingleImageForBatch(
        preparedImagePath: String,
        mode: AnalysisExecutionMode,
        runOcr: Boolean = true,
    ): Result<com.searchai.app.ai.analysis.SingleImageExecutionOutput> {
        if (!engine.isReady()) {
            return Result.failure(IllegalStateException("Load Gemma 4 E2B before starting batch analysis."))
        }
        val compat = compatibilityChecker.evaluate()
        val effectiveMode = if (mode == AnalysisExecutionMode.FULL_MULTI_PASS && compat.supportsMultiPass) {
            AnalysisExecutionMode.FULL_MULTI_PASS
        } else {
            AnalysisExecutionMode.REDUCED_SINGLE_PASS
        }

        val ocrOutput = if (runOcr) {
            ocrAnalysisEngine.recognizeText(
                absoluteImagePath = preparedImagePath,
                maxDimension = compat.maxRecommendedImageDimension.coerceAtLeast(1024),
            ).getOrNull()
        } else {
            null
        }
        val ocrHints = ocrOutput?.blocks?.map { it.text }.orEmpty()

        val aiResult = if (effectiveMode == AnalysisExecutionMode.FULL_MULTI_PASS) {
            multiPassCoordinator.runMultiPass(
                absoluteImagePath = preparedImagePath,
                ocrHintLines = ocrHints,
                onProgress = {},
            )
        } else {
            val prompt = ImageAnalysisPrompts.getPromptOrNull(
                AnalysisPromptId.GENERAL_IMAGE_UNDERSTANDING,
                preferJsonOutput = true,
            ) ?: ImageAnalysisPrompts.GENERAL_IMAGE_UNDERSTANDING_JSON_PROMPT
            imageAnalysisEngine.analyzeStreaming(
                absoluteImagePath = preparedImagePath,
                prompt = prompt,
                onChunk = {},
            )
        }

        return aiResult.map { parsed ->
            com.searchai.app.ai.analysis.SingleImageExecutionOutput(
                response = parsed,
                ocrOutput = ocrOutput,
            )
        }
    }

    /**
     * Runs bundled 100% offline ML Kit OCR independently of Gemma 4 E2B.
     */
    fun runLocalOcr(preparedImagePath: String?) {
        if (preparedImagePath.isNullOrBlank()) {
            _uiState.update { it.copy(ocrErrorMessage = "Select and prepare a valid image first.") }
            return
        }
        if (ocrJob?.isActive == true) return

        ocrJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunningOcr = true,
                    ocrErrorMessage = null,
                )
            }
            val result = ocrAnalysisEngine.recognizeText(preparedImagePath)
            result.fold(
                onSuccess = { output ->
                    _uiState.update {
                        it.copy(
                            isRunningOcr = false,
                            ocrOutput = output,
                            ocrErrorMessage = null,
                            infoMessage = if (output.rawText.isBlank()) {
                                "OCR complete: no readable text detected."
                            } else {
                                "OCR extracted ${output.blocks.size} text block(s) in ${output.durationMs} ms."
                            },
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isRunningOcr = false,
                            ocrErrorMessage = error.message ?: "Offline OCR failed.",
                        )
                    }
                },
            )
        }
    }

    /**
     * Runs the dedicated [CharacterAnalysisEngine] against the prepared image when needed.
     */
    fun runCharacterAnalysis(preparedImagePath: String?) {
        if (preparedImagePath.isNullOrBlank() || !engine.isReady()) return
        if (inferenceJob?.isActive == true) return

        inferenceJob = viewModelScope.launch {
            _uiState.update { it.copy(modelStatus = ModelStatus.RUNNING, errorMessage = null) }
            val result = characterAnalysisEngine.analyzeCharacters(preparedImagePath)
            result.fold(
                onSuccess = { characters ->
                    _uiState.update { state ->
                        val base = state.lastImageResponse?.structured ?: com.searchai.app.ai.analysis.StructuredImageAnalysis(status = "success")
                        val updatedStructured = base.copy(
                            characters = characters,
                            characterCount = characters.size,
                        )
                        val updatedResponse = state.lastImageResponse?.copy(structured = updatedStructured)
                            ?: com.searchai.app.ai.analysis.ParsedAiResponse(
                                rawText = "",
                                structured = updatedStructured,
                                isValidJson = true,
                                backendUsed = engine.activeBackend ?: ExecutionBackend.CPU,
                                inferenceDurationMs = 0L,
                                visionInputVerified = true,
                            )
                        state.copy(
                            modelStatus = ModelStatus.READY,
                            lastImageResponse = updatedResponse,
                            infoMessage = "Detected ${characters.size} distinguishable character(s).",
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.ERROR,
                            errorMessage = error.message ?: "Character analysis failed.",
                        )
                    }
                },
            )
        }
    }

    /**
     * Runs the dedicated [EmotionAnalysisEngine] against the prepared image.
     */
    fun runEmotionAnalysis(preparedImagePath: String?) {
        if (preparedImagePath.isNullOrBlank() || !engine.isReady()) return
        if (inferenceJob?.isActive == true) return

        inferenceJob = viewModelScope.launch {
            _uiState.update { it.copy(modelStatus = ModelStatus.RUNNING, errorMessage = null) }
            val result = emotionAnalysisEngine.estimateEmotions(preparedImagePath)
            result.fold(
                onSuccess = { estimates ->
                    _uiState.update { state ->
                        val base = state.lastImageResponse?.structured ?: com.searchai.app.ai.analysis.StructuredImageAnalysis(status = "success")
                        val byId = estimates.associateBy { it.characterId }
                        val mergedChars = if (base.characters.isEmpty()) {
                            estimates.map { est ->
                                com.searchai.app.ai.analysis.CharacterAnalysis(
                                    characterId = est.characterId,
                                    estimatedEmotion = est.label.displayName,
                                    emotionConfidence = est.confidence,
                                    emotionEvidence = est.visualEvidence,
                                )
                            }
                        } else {
                            base.characters.map { ch ->
                                val match = byId[ch.characterId]
                                if (match != null) {
                                    ch.copy(
                                        estimatedEmotion = match.label.displayName,
                                        emotionConfidence = match.confidence,
                                        emotionEvidence = match.visualEvidence,
                                    )
                                } else {
                                    ch
                                }
                            }
                        }
                        val updatedStructured = base.copy(characters = mergedChars)
                        val updatedResponse = state.lastImageResponse?.copy(structured = updatedStructured)
                            ?: com.searchai.app.ai.analysis.ParsedAiResponse(
                                rawText = "",
                                structured = updatedStructured,
                                isValidJson = true,
                                backendUsed = engine.activeBackend ?: ExecutionBackend.CPU,
                                inferenceDurationMs = 0L,
                                visionInputVerified = true,
                            )
                        state.copy(
                            modelStatus = ModelStatus.READY,
                            lastImageResponse = updatedResponse,
                            infoMessage = "Emotion estimates updated (AI estimate only).",
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.ERROR,
                            errorMessage = error.message ?: "Emotion analysis failed.",
                        )
                    }
                },
            )
        }
    }

    /**
     * Runs the dedicated [DialogueAnalysisEngine] using local OCR lines as optional grounding hints.
     */
    fun runDialogueExtraction(preparedImagePath: String?) {
        if (preparedImagePath.isNullOrBlank() || !engine.isReady()) return
        if (inferenceJob?.isActive == true) return

        val ocrHints = _uiState.value.ocrOutput?.blocks?.map { it.text }.orEmpty()
        inferenceJob = viewModelScope.launch {
            _uiState.update { it.copy(modelStatus = ModelStatus.RUNNING, errorMessage = null) }
            val result = dialogueAnalysisEngine.extractDialogues(preparedImagePath, ocrHints)
            result.fold(
                onSuccess = { dialogues ->
                    _uiState.update { state ->
                        val base = state.lastImageResponse?.structured ?: com.searchai.app.ai.analysis.StructuredImageAnalysis(status = "success")
                        val updatedStructured = base.copy(dialogues = dialogues)
                        val updatedResponse = state.lastImageResponse?.copy(structured = updatedStructured)
                            ?: com.searchai.app.ai.analysis.ParsedAiResponse(
                                rawText = "",
                                structured = updatedStructured,
                                isValidJson = true,
                                backendUsed = engine.activeBackend ?: ExecutionBackend.CPU,
                                inferenceDurationMs = 0L,
                                visionInputVerified = true,
                            )
                        state.copy(
                            modelStatus = ModelStatus.READY,
                            lastImageResponse = updatedResponse,
                            infoMessage = "Extracted ${dialogues.size} visible dialogue item(s).",
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            modelStatus = if (engine.isReady()) ModelStatus.READY else ModelStatus.ERROR,
                            errorMessage = error.message ?: "Dialogue extraction failed.",
                        )
                    }
                },
            )
        }
    }

    fun startEditingDialogue(entry: DialogueEntry) {
        _uiState.update { it.copy(editingDialogue = entry) }
    }

    fun cancelEditingDialogue() {
        _uiState.update { it.copy(editingDialogue = null) }
    }

    /**
     * Saves a user edit into a separate overlay map — original AI extraction remains untouched.
     */
    fun saveDialogueEdit(dialogueId: String, updatedText: String) {
        _uiState.update { state ->
            val updatedMap = state.editedDialogues.toMutableMap()
            updatedMap[dialogueId] = updatedText
            state.copy(
                editedDialogues = updatedMap,
                editingDialogue = null,
                infoMessage = "Dialogue edit saved.",
            )
        }
    }

    fun revertDialogueEdit(dialogueId: String) {
        _uiState.update { state ->
            val updatedMap = state.editedDialogues.toMutableMap()
            updatedMap.remove(dialogueId)
            state.copy(
                editedDialogues = updatedMap,
                infoMessage = "Reverted to original extracted text.",
            )
        }
    }

    fun notifyCopied(message: String) {
        _uiState.update { it.copy(infoMessage = message) }
    }

    fun cancelInference() {
        val job = inferenceJob
        viewModelScope.launch {
            engine.cancelActiveInference()
            job?.cancel()
        }
    }

    fun consumeInfoMessage() {
        _uiState.update { it.copy(infoMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    override fun onCleared() {
        downloadJob?.cancel()
        loadJob?.cancel()
        inferenceJob?.cancel()
        ocrJob?.cancel()
        ocrAnalysisEngine.close()
        engine.shutdown()
        super.onCleared()
    }
}
