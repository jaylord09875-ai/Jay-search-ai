package com.searchai.app.ai.engine

/**
 * Lifecycle state of a local on-device AI inference engine.
 */
enum class LocalEngineStatus {
    NOT_INITIALIZED,
    INITIALIZING,
    READY,
    UNAVAILABLE,
    ERROR,
}

/**
 * Contract for managing a local on-device AI engine lifecycle.
 *
 * Architectural placeholder only: no model runtime (including Gemma 4 E2B) is integrated,
 * downloaded, or executed in Step 1. Runtime selection and Android image-input support
 * will be evaluated in a later phase.
 */
interface LocalAIEngine {
    val status: LocalEngineStatus

    val activeConfiguration: ModelConfiguration?

    suspend fun initialize(configuration: ModelConfiguration): LocalEngineStatus

    suspend fun release()

    fun isReady(): Boolean = status == LocalEngineStatus.READY
}
