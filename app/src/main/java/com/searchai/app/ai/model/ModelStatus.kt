package com.searchai.app.ai.model

import androidx.compose.runtime.Immutable

/**
 * Exact lifecycle statuses exposed for local Gemma 4 E2B model management and inference.
 */
enum class ModelStatus(val label: String) {
    NOT_INSTALLED("Not installed"),
    DOWNLOADING("Downloading"),
    VERIFYING("Verifying integrity"),
    INSTALLED("Installed"),
    LOADING("Loading"),
    READY("Ready"),
    RUNNING("Running"),
    ERROR("Error"),
}

/**
 * Verified official Gemma 4 E2B LiteRT-LM artifact metadata from Hugging Face.
 */
object OfficialGemmaModelSpec {
    const val MODEL_ID: String = "gemma-4-E2B-it"
    const val MODEL_DISPLAY_NAME: String = "Gemma 4 E2B IT"
    const val RUNTIME_NAME: String = "LiteRT-LM"
    const val RUNTIME_VERSION: String = "0.21.0"
    const val ARTIFACT_FILE_NAME: String = "gemma-4-E2B-it.litertlm"
    const val REPOSITORY_URL: String = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm"
    const val DOWNLOAD_URL: String =
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm?download=true"

    // Verified directly from Hugging Face LFS metadata API on 2026-12-29.
    const val EXPECTED_SIZE_BYTES: Long = 2_481_831_936L
    const val EXPECTED_SHA256: String =
        "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415"

    // Conservative safety buffers for download + extraction/cache + runtime execution.
    const val STORAGE_BUFFER_BYTES: Long = 512L * 1024L * 1024L // 512 MB buffer beyond model size
    const val RECOMMENDED_MIN_RAM_BYTES: Long = 4L * 1024L * 1024L * 1024L // 4 GB device RAM
    const val RECOMMENDED_FREE_RAM_BYTES: Long = 1_536L * 1024L * 1024L // ~1.5 GB free RAM before load
}

/**
 * Snapshot of active or paused model download progress.
 */
@Immutable
data class ModelDownloadProgress(
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES,
    val isPaused: Boolean = false,
) {
    val fraction: Float
        get() = if (totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val percentage: Int
        get() = (fraction * 100f).toInt().coerceIn(0, 100)
}
