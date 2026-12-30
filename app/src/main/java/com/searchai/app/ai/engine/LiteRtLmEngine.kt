package com.searchai.app.ai.engine

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Modality
import com.google.ai.edge.litertlm.ModelInfo
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.searchai.app.ai.prompt.ImageAnalysisPrompts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Capability metadata inspected directly from a local `.litertlm` model artifact.
 */
data class ModelCapabilityInfo(
    val supportsText: Boolean,
    val supportsVision: Boolean,
    val supportsAudio: Boolean,
    val supportsVideo: Boolean,
    val maxContextTokens: Int,
    val maxVisionTokenBudget: Int,
    val textBackends: List<String>,
    val visionBackends: List<String>,
)

/**
 * Real LiteRT-LM 0.21.0 Android engine managing Gemma 4 E2B lifecycle, single-owner threading,
 * multimodal vision input, streaming responses, cancellation, and safe resource cleanup.
 */
class LiteRtLmEngine(
    private val cacheDirPath: String,
) : LocalAIEngine {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "searchai-litertlm").apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()

    private val isBusyFlag = AtomicBoolean(false)

    @Volatile
    private var engineInstance: Engine? = null

    @Volatile
    private var activeConversation: Conversation? = null

    @Volatile
    override var status: LocalEngineStatus = LocalEngineStatus.NOT_INITIALIZED
        private set

    @Volatile
    override var activeConfiguration: ModelConfiguration? = null
        private set

    @Volatile
    var activeBackend: ExecutionBackend? = null
        private set

    @Volatile
    var activeVisionBackend: ExecutionBackend? = null
        private set

    @Volatile
    var capabilityInfo: ModelCapabilityInfo? = null
        private set

    @Volatile
    var lastError: String? = null
        private set

    /**
     * Reads actual model capabilities from the `.litertlm` bundle via [ModelInfo.from].
     */
    suspend fun inspectModel(modelPath: String): Result<ModelCapabilityInfo> = withContext(dispatcher) {
        val file = File(modelPath)
        if (!file.exists() || file.length() <= 0L) {
            return@withContext Result.failure(IllegalArgumentException("Model file does not exist or is empty."))
        }
        try {
            ModelInfo.from(file.absolutePath).use { info ->
                val modalities = info.inputModalities()
                val textBackends = info.supportedBackends(Modality.TEXT).map { it.name }
                val visionBackends = info.supportedBackends(Modality.VISION).map { it.name }
                Result.success(
                    ModelCapabilityInfo(
                        supportsText = modalities.text,
                        supportsVision = modalities.vision,
                        supportsAudio = modalities.audio,
                        supportsVideo = modalities.video,
                        maxContextTokens = info.maxContextTokens(),
                        maxVisionTokenBudget = info.maxVisionTokenBudget(),
                        textBackends = textBackends,
                        visionBackends = visionBackends,
                    ),
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Initializes the LiteRT-LM runtime off the main thread.
     * Prevents duplicate initialization and falls back cleanly from GPU to CPU only when supported.
     */
    override suspend fun initialize(configuration: ModelConfiguration): LocalEngineStatus =
        withContext(dispatcher) {
            val modelPath = configuration.modelPath
            if (modelPath.isNullOrBlank() || !File(modelPath).exists()) {
                lastError = "Verified model file not found at configured path."
                status = LocalEngineStatus.ERROR
                return@withContext status
            }

            // Prevent duplicate initialization if already loaded with the same model path.
            if (status == LocalEngineStatus.READY &&
                engineInstance != null &&
                activeConfiguration?.modelPath == modelPath
            ) {
                return@withContext LocalEngineStatus.READY
            }

            if (status == LocalEngineStatus.INITIALIZING) {
                return@withContext status
            }

            // Cleanly release any previous engine instance before loading a new one.
            releaseOnExecutor()

            status = LocalEngineStatus.INITIALIZING
            lastError = null

            val inspected = try {
                ModelInfo.from(modelPath).use { info ->
                    val modalities = info.inputModalities()
                    ModelCapabilityInfo(
                        supportsText = modalities.text,
                        supportsVision = modalities.vision,
                        supportsAudio = modalities.audio,
                        supportsVideo = modalities.video,
                        maxContextTokens = info.maxContextTokens(),
                        maxVisionTokenBudget = info.maxVisionTokenBudget(),
                        textBackends = info.supportedBackends(Modality.TEXT).map { it.name },
                        visionBackends = info.supportedBackends(Modality.VISION).map { it.name },
                    )
                }
            } catch (e: Exception) {
                capabilityInfo = null
                lastError = "Unable to inspect model metadata: ${e.message ?: "invalid model artifact"}"
                status = LocalEngineStatus.ERROR
                return@withContext status
            }

            capabilityInfo = inspected

            // Order backend attempts conservatively based on user preference and actual capabilities.
            val candidateBackends = when (configuration.preferredBackend) {
                ExecutionBackend.GPU -> listOf(ExecutionBackend.GPU, ExecutionBackend.CPU)
                ExecutionBackend.AUTO -> listOf(ExecutionBackend.CPU)
                ExecutionBackend.CPU -> listOf(ExecutionBackend.CPU)
                ExecutionBackend.NPU -> listOf(ExecutionBackend.CPU)
            }

            var lastInitFailure: Throwable? = null
            for (backendChoice in candidateBackends) {
                try {
                    val runtimeBackend = toLiteRtBackend(backendChoice)
                    val visionBackend = if (inspected.supportsVision) {
                        toLiteRtBackend(backendChoice)
                    } else {
                        null
                    }
                    val engineConfig = EngineConfig(
                        modelPath = modelPath,
                        backend = runtimeBackend,
                        visionBackend = visionBackend,
                        cacheDir = cacheDirPath,
                    )
                    val candidate = Engine(engineConfig)
                    // IMPORTANT: Only store `engineInstance` AFTER `initialize()` returns cleanly.
                    candidate.initialize()

                    engineInstance = candidate
                    activeConfiguration = configuration
                    activeBackend = backendChoice
                    activeVisionBackend = if (inspected.supportsVision) backendChoice else null
                    status = LocalEngineStatus.READY
                    lastError = null
                    return@withContext LocalEngineStatus.READY
                } catch (t: Throwable) {
                    // Never call close() on an engine whose initialize() threw.
                    lastInitFailure = t
                }
            }

            engineInstance = null
            activeConfiguration = null
            activeBackend = null
            activeVisionBackend = null
            lastError = "LiteRT-LM failed to initialize: ${lastInitFailure?.message ?: "unknown error"}"
            status = LocalEngineStatus.ERROR
            return@withContext LocalEngineStatus.ERROR
        }

    /**
     * Streams a real text-only inference response for diagnostic verification.
     */
    fun generateTextStream(
        prompt: String,
        temperature: Double = 0.2,
    ): Flow<String> = runStreamingConversation(
        contents = Contents.of(Content.Text(prompt)),
        requireVision = false,
        temperature = temperature,
    )

    /**
     * Streams a real multimodal image + text inference response through Gemma's vision encoder.
     * Fails loudly if the loaded model does not support vision or the image file is invalid.
     */
    fun generateWithImageStream(
        absoluteImagePath: String,
        prompt: String,
        temperature: Double = 0.2,
    ): Flow<String> {
        val file = File(absoluteImagePath)
        if (!file.exists() || file.length() <= 0L) {
            return callbackFlow {
                close(IllegalArgumentException("Prepared image file is missing or empty."))
            }
        }
        return runStreamingConversation(
            contents = Contents.of(
                Content.ImageFile(file.absolutePath),
                Content.Text(prompt),
            ),
            requireVision = true,
            temperature = temperature,
        )
    }

    private fun runStreamingConversation(
        contents: Contents,
        requireVision: Boolean,
        temperature: Double,
    ): Flow<String> = callbackFlow {
        val job = launch(dispatcher) {
            val engine = engineInstance
            if (engine == null || status != LocalEngineStatus.READY) {
                close(IllegalStateException("Local AI engine is not loaded and ready."))
                return@launch
            }
            if (requireVision && capabilityInfo?.supportsVision != true) {
                close(
                    UnsupportedOperationException(
                        "The loaded model does not expose a vision encoder in this runtime configuration.",
                    ),
                )
                return@launch
            }
            if (!isBusyFlag.compareAndSet(false, true)) {
                close(IllegalStateException("Another inference request is already running."))
                return@launch
            }

            var conversation: Conversation? = null
            try {
                val config = ConversationConfig(
                    systemInstruction = Contents.of(ImageAnalysisPrompts.SYSTEM_INSTRUCTION),
                    samplerConfig = SamplerConfig(
                        topK = 40,
                        topP = 0.95,
                        temperature = temperature.coerceIn(0.0, 2.0),
                        seed = 0,
                    ),
                    thinkingConfig = ThinkingConfig(
                        enableThinking = false,
                        thinkingTokenBudget = 0,
                    ),
                )
                conversation = engine.createConversation(config)
                activeConversation = conversation

                conversation.sendMessageStream(contents).collect { message ->
                    val chunk = message.toString()
                    if (chunk.isNotEmpty()) {
                        trySend(chunk)
                    }
                }
                close()
            } catch (cancel: CancellationException) {
                cancelConversationSafely(conversation)
                close(cancel)
            } catch (t: Throwable) {
                lastError = t.message ?: "Inference failed"
                close(t)
            } finally {
                closeConversationSafely(conversation)
                if (activeConversation === conversation) {
                    activeConversation = null
                }
                isBusyFlag.set(false)
            }
        }

        awaitClose {
            if (job.isActive) {
                executor.execute {
                    cancelConversationSafely(activeConversation)
                }
                job.cancel()
            }
        }
    }

    /**
     * Requests cancellation of any currently streaming inference on the owning executor thread.
     */
    suspend fun cancelActiveInference() = withContext(dispatcher) {
        cancelConversationSafely(activeConversation)
    }

    /**
     * Unloads the model and releases native LiteRT-LM resources safely (close-once guarantee).
     */
    override suspend fun release() = withContext(dispatcher) {
        releaseOnExecutor()
    }

    private fun releaseOnExecutor() {
        val conv = activeConversation
        activeConversation = null
        cancelConversationSafely(conv)
        closeConversationSafely(conv)

        val engine = engineInstance
        engineInstance = null
        if (engine != null) {
            try {
                engine.close()
            } catch (_: IllegalStateException) {
                // Already closed — guarded to avoid double-close crash.
            } catch (_: Exception) {
                // Ignore native close failure cleanly during teardown.
            }
        }
        isBusyFlag.set(false)
        activeConfiguration = null
        activeBackend = null
        activeVisionBackend = null
        status = LocalEngineStatus.NOT_INITIALIZED
    }

    private fun cancelConversationSafely(conversation: Conversation?) {
        if (conversation == null) return
        try {
            conversation.cancelProcess()
        } catch (_: Exception) {
            // Conversation may already be idle or closed.
        }
    }

    private fun closeConversationSafely(conversation: Conversation?) {
        if (conversation == null) return
        try {
            conversation.close()
        } catch (_: IllegalStateException) {
            // Already closed.
        } catch (_: Exception) {
            // Ignore safely.
        }
    }

    private fun toLiteRtBackend(backend: ExecutionBackend): Backend = when (backend) {
        ExecutionBackend.GPU -> Backend.GPU()
        ExecutionBackend.CPU,
        ExecutionBackend.AUTO,
        ExecutionBackend.NPU,
        -> Backend.CPU()
    }

    /**
     * Releases executor resources permanently when the owning Application/ViewModel shuts down.
     */
    fun shutdown() {
        executor.execute {
            releaseOnExecutor()
            executor.shutdown()
        }
    }
}
