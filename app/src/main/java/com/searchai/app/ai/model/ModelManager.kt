package com.searchai.app.ai.model

import android.content.Context
import com.searchai.app.ai.compatibility.DeviceCompatibilityChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Manages local storage, resumable HTTPS download (user-initiated only), SHA-256 verification,
 * installation state checks, and deletion for the official Gemma 4 E2B `.litertlm` artifact.
 *
 * The model is stored strictly inside app-specific `filesDir/models/` and is never bundled in the APK.
 */
class ModelManager(
    private val context: Context,
    private val compatibilityChecker: DeviceCompatibilityChecker,
) {
    val modelsDirectory: File
        get() = File(context.filesDir, MODELS_DIR_NAME).apply { if (!exists()) mkdirs() }

    val runtimeCacheDirectory: File
        get() = File(context.cacheDir, RUNTIME_CACHE_DIR_NAME).apply { if (!exists()) mkdirs() }

    val modelFile: File
        get() = File(modelsDirectory, OfficialGemmaModelSpec.ARTIFACT_FILE_NAME)

    val partialFile: File
        get() = File(modelsDirectory, "${OfficialGemmaModelSpec.ARTIFACT_FILE_NAME}.part")

    private val verifiedMarkerFile: File
        get() = File(modelsDirectory, "${OfficialGemmaModelSpec.ARTIFACT_FILE_NAME}.sha256")

    fun getPartialDownloadedBytes(): Long {
        return partialFile.takeIf { it.exists() }?.length() ?: 0L
    }

    /**
     * Checks whether the official model file is present AND previously verified against SHA-256.
     * Never reports a partial or unverified file as installed.
     */
    fun isModelInstalledAndVerified(): Boolean {
        if (!modelFile.exists() || !verifiedMarkerFile.exists()) return false
        if (modelFile.length() != OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES) return false
        val savedHash = runCatching { verifiedMarkerFile.readText().trim().lowercase() }.getOrNull()
        return savedHash == OfficialGemmaModelSpec.EXPECTED_SHA256.lowercase()
    }

    fun getInstalledModelPathOrNull(): String? {
        return modelFile.absolutePath.takeIf { isModelInstalledAndVerified() }
    }

    /**
     * Downloads `gemma-4-E2B-it.litertlm` from the official Hugging Face repository with HTTP Range
     * pause/resume support, followed by full SHA-256 integrity verification before marking installed.
     */
    suspend fun downloadAndVerify(
        onStatusChanged: (ModelStatus) -> Unit,
        onProgress: (ModelDownloadProgress) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        if (isModelInstalledAndVerified()) {
            onStatusChanged(ModelStatus.INSTALLED)
            return@withContext Result.success(modelFile)
        }

        val existingBytes = getPartialDownloadedBytes()
        val remainingBytes = (OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES - existingBytes).coerceAtLeast(0L)
        val compat = compatibilityChecker.evaluate(requiredModelBytes = remainingBytes)
        if (!compat.isStorageSufficient) {
            return@withContext Result.failure(
                IOException("Insufficient storage space. Free up space before downloading Gemma 4 E2B."),
            )
        }

        onStatusChanged(ModelStatus.DOWNLOADING)
        onProgress(
            ModelDownloadProgress(
                downloadedBytes = existingBytes,
                totalBytes = OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES,
                isPaused = false,
            ),
        )

        var connection: HttpURLConnection? = null
        try {
            val resolved = openHttpsFollowingRedirects(
                initialUrl = OfficialGemmaModelSpec.DOWNLOAD_URL,
                rangeStartBytes = existingBytes,
            )
            connection = resolved.connection
            val code = resolved.responseCode

            val appendMode = when (code) {
                HttpURLConnection.HTTP_PARTIAL -> true
                HttpURLConnection.HTTP_OK -> false
                416 -> {
                    // Range not satisfiable — verify existing partial file if size matches.
                    if (partialFile.length() == OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES) {
                        return@withContext finalizeAndVerify(onStatusChanged)
                    }
                    partialFile.delete()
                    return@withContext Result.failure(
                        IOException("Partial download was inconsistent. Tap Download to restart."),
                    )
                }
                else -> {
                    return@withContext Result.failure(
                        IOException("Official model host returned HTTP $code."),
                    )
                }
            }

            var totalRead = if (appendMode) existingBytes else 0L
            val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
            var lastReportedBytes = totalRead

            BufferedInputStream(connection.inputStream, DOWNLOAD_BUFFER_SIZE).use { input ->
                FileOutputStream(partialFile, appendMode).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        totalRead += read

                        if (totalRead - lastReportedBytes >= PROGRESS_REPORT_STEP_BYTES ||
                            totalRead >= OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES
                        ) {
                            lastReportedBytes = totalRead
                            onProgress(
                                ModelDownloadProgress(
                                    downloadedBytes = totalRead,
                                    totalBytes = OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES,
                                    isPaused = false,
                                ),
                            )
                        }
                    }
                    output.flush()
                }
            }

            finalizeAndVerify(onStatusChanged)
        } catch (cancel: CancellationException) {
            onProgress(
                ModelDownloadProgress(
                    downloadedBytes = getPartialDownloadedBytes(),
                    totalBytes = OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES,
                    isPaused = true,
                ),
            )
            throw cancel
        } catch (e: IOException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(IOException("Model download failed: ${e.message ?: "unexpected error"}", e))
        } finally {
            connection?.disconnect()
        }
    }

    /**
     * Verifies an existing downloaded file's exact size and SHA-256 hash.
     */
    suspend fun verifyInstalledFile(): Result<Boolean> = withContext(Dispatchers.IO) {
        if (!modelFile.exists()) return@withContext Result.success(false)
        if (modelFile.length() != OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES) {
            return@withContext Result.failure(
                IOException("Installed model size mismatch (${modelFile.length()} bytes)."),
            )
        }
        val matches = verifyFileSha256(modelFile, OfficialGemmaModelSpec.EXPECTED_SHA256)
        if (matches) {
            verifiedMarkerFile.writeText(OfficialGemmaModelSpec.EXPECTED_SHA256)
            Result.success(true)
        } else {
            verifiedMarkerFile.delete()
            Result.failure(IOException("SHA-256 integrity verification failed."))
        }
    }

    /**
     * Deletes the installed model, partial download, verification marker, and runtime cache.
     */
    suspend fun deleteModelFiles(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            modelFile.delete()
            partialFile.delete()
            verifiedMarkerFile.delete()
            runtimeCacheDirectory.deleteRecursively()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun finalizeAndVerify(
        onStatusChanged: (ModelStatus) -> Unit,
    ): Result<File> {
        if (partialFile.length() != OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES) {
            return Result.failure(
                IOException(
                    "Downloaded file size mismatch: expected ${OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES} bytes, got ${partialFile.length()} bytes.",
                ),
            )
        }

        onStatusChanged(ModelStatus.VERIFYING)
        val valid = verifyFileSha256(partialFile, OfficialGemmaModelSpec.EXPECTED_SHA256)
        if (!valid) {
            partialFile.delete()
            verifiedMarkerFile.delete()
            return Result.failure(
                IOException("Downloaded file failed SHA-256 integrity verification and was removed."),
            )
        }

        if (modelFile.exists()) {
            modelFile.delete()
        }
        if (!partialFile.renameTo(modelFile)) {
            return Result.failure(IOException("Failed to finalize model file in app storage."))
        }
        verifiedMarkerFile.writeText(OfficialGemmaModelSpec.EXPECTED_SHA256)
        onStatusChanged(ModelStatus.INSTALLED)
        return Result.success(modelFile)
    }

    private data class OpenedConnection(
        val connection: HttpURLConnection,
        val responseCode: Int,
    )

    private fun openHttpsFollowingRedirects(
        initialUrl: String,
        rangeStartBytes: Long,
        maxRedirects: Int = 5,
    ): OpenedConnection {
        var currentUrl = initialUrl
        repeat(maxRedirects + 1) {
            val parsed = URL(currentUrl)
            if (parsed.protocol.lowercase() != "https") {
                throw IOException("Refusing non-HTTPS model download redirect.")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 30_000
                requestMethod = "GET"
                setRequestProperty("Accept-Encoding", "identity")
                buildRangeHeader(rangeStartBytes)?.let { rangeHeader ->
                    setRequestProperty("Range", rangeHeader)
                }
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Invalid redirect while downloading model.")
                }
                currentUrl = URL(parsed, location).toString()
            } else {
                return OpenedConnection(conn, code)
            }
        }
        throw IOException("Too many redirects while downloading model.")
    }

    companion object {
        private const val MODELS_DIR_NAME = "models"
        private const val RUNTIME_CACHE_DIR_NAME = "litertlm_cache"
        private const val DOWNLOAD_BUFFER_SIZE = 64 * 1024
        private const val PROGRESS_REPORT_STEP_BYTES = 1024L * 1024L // update UI every ~1 MB

        fun buildRangeHeader(existingBytes: Long): String? {
            return if (existingBytes > 0L) "bytes=$existingBytes-" else null
        }

        fun verifyFileSha256(file: File, expectedHex: String): Boolean {
            if (!file.exists()) return false
            return try {
                val digest = MessageDigest.getInstance("SHA-256")
                FileInputStream(file).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        digest.update(buffer, 0, read)
                    }
                }
                val computed = digest.digest().joinToString("") { "%02x".format(it) }
                computed.equals(expectedHex.trim(), ignoreCase = true)
            } catch (_: Exception) {
                false
            }
        }
    }
}
