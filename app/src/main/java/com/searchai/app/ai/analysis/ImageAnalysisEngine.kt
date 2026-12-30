package com.searchai.app.ai.analysis

/**
 * Contract for performing local image understanding against an initialized AI engine.
 *
 * Architectural placeholder only. No concrete implementation is provided in Step 1.
 * Gemma 4 E2B runtime integration and image-input support will be evaluated in a later phase.
 */
interface ImageAnalysisEngine {
    suspend fun analyze(request: AnalysisRequest): AnalysisResult
}
