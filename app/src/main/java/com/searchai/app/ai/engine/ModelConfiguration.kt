package com.searchai.app.ai.engine

import kotlinx.serialization.Serializable

/**
 * Configuration contract for a future on-device AI engine.
 *
 * Architectural placeholder only. The actual Gemma 4 E2B runtime and Android-compatible
 * image-input support will be evaluated in a later phase.
 */
@Serializable
data class ModelConfiguration(
    val modelId: String,
    val modelDisplayName: String,
    val modelPath: String? = null,
    val maxOutputTokens: Int = 512,
    val temperature: Float = 0.2f,
    val preferredBackend: ExecutionBackend = ExecutionBackend.AUTO,
)

/**
 * Candidate execution backends for future local inference evaluation.
 */
@Serializable
enum class ExecutionBackend {
    AUTO,
    CPU,
    GPU,
    NPU,
}
