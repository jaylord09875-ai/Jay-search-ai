package com.searchai.app.data.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Result of persisting an analysed image into app-private history storage.
 */
data class PersistedImageRef(
    val managedPath: String,
    val contentHash: String,
)

/**
 * Manages app-private persistent copies of saved history images in `filesDir/history_images/`.
 *
 * - Content-addressed by SHA-256 prefix so duplicate saves never duplicate image files on disk.
 * - Keeps images accessible across app restarts even when temporary Photo Picker URIs expire.
 * - Never uploads images or touches original user gallery files.
 * - Safe deletion helper checks that the file belongs strictly inside `history_images/`.
 */
class HistoryImageManager(
    private val context: Context,
) {
    val historyImagesDir: File
        get() = File(context.filesDir, HISTORY_IMAGES_DIR).apply { if (!exists()) mkdirs() }

    /**
     * Copies [sourceFilePath] (preferred app-prepared copy) or [sourceUriString] into
     * app-private `filesDir/history_images/` deduplicated by SHA-256 hash.
     */
    suspend fun persistImage(
        sourceFilePath: String?,
        sourceUriString: String?,
        preferredMimeType: String?,
    ): Result<PersistedImageRef> = withContext(Dispatchers.IO) {
        val ext = extensionForMime(preferredMimeType)
        try {
            val bytesHash = computeHashFromSource(sourceFilePath, sourceUriString)
                ?: return@withContext Result.failure(
                    IllegalStateException("Unable to read source image to save with report."),
                )

            val fileName = buildSafeFileName(bytesHash, ext)
            val destination = File(historyImagesDir, fileName)

            if (!destination.exists() || destination.length() <= 0L) {
                val tempTarget = File(historyImagesDir, "${fileName}.tmp")
                val copied = copyFromSource(sourceFilePath, sourceUriString, tempTarget)
                if (!copied || tempTarget.length() <= 0L) {
                    tempTarget.delete()
                    return@withContext Result.failure(
                        IllegalStateException("Failed to copy image into private history storage."),
                    )
                }
                if (destination.exists()) destination.delete()
                if (!tempTarget.renameTo(destination)) {
                    tempTarget.delete()
                    return@withContext Result.failure(
                        IllegalStateException("Failed to finalize saved history image."),
                    )
                }
            }

            Result.success(
                PersistedImageRef(
                    managedPath = destination.absolutePath,
                    contentHash = bytesHash,
                ),
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Deletes a managed history image ONLY when called by the repository after verifying
     * zero remaining database references point to it.
     */
    fun deleteIfOwned(managedPath: String?) {
        if (managedPath.isNullOrBlank()) return
        try {
            val candidate = File(managedPath).canonicalFile
            val root = historyImagesDir.canonicalFile
            if (candidate.path.startsWith(root.path) && candidate.exists()) {
                candidate.delete()
            }
        } catch (_: Exception) {
            // Safe no-op on cleanup failure.
        }
    }

    /**
     * Loads a bounded preview or thumbnail bitmap from a saved app-private image file.
     */
    suspend fun loadBitmap(managedPath: String?, maxDimension: Int = 1024): Bitmap? =
        withContext(Dispatchers.IO) {
            if (managedPath.isNullOrBlank()) return@withContext null
            val file = File(managedPath)
            if (!file.exists()) return@withContext null
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = ImageProcessor.calculateInSampleSize(
                        srcWidth = bounds.outWidth,
                        srcHeight = bounds.outHeight,
                        reqWidth = maxDimension,
                        reqHeight = maxDimension,
                    )
                }
                BitmapFactory.decodeFile(file.absolutePath, opts)
            } catch (_: OutOfMemoryError) {
                null
            } catch (_: Exception) {
                null
            }
        }

    private fun computeHashFromSource(filePath: String?, uriString: String?): String? {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        val hashed = try {
            if (!filePath.isNullOrBlank() && File(filePath).exists()) {
                FileInputStream(filePath).use { input ->
                    updateDigest(input, digest, buffer)
                }
                true
            } else if (!uriString.isNullOrBlank()) {
                context.contentResolver.openInputStream(Uri.parse(uriString))?.use { input ->
                    updateDigest(input, digest, buffer)
                    true
                } ?: false
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
        if (!hashed) return null
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copyFromSource(filePath: String?, uriString: String?, destination: File): Boolean {
        val buffer = ByteArray(64 * 1024)
        return try {
            if (!filePath.isNullOrBlank() && File(filePath).exists()) {
                FileInputStream(filePath).use { input ->
                    FileOutputStream(destination).use { output ->
                        copyStream(input, output, buffer)
                    }
                }
                true
            } else if (!uriString.isNullOrBlank()) {
                context.contentResolver.openInputStream(Uri.parse(uriString))?.use { input ->
                    FileOutputStream(destination).use { output ->
                        copyStream(input, output, buffer)
                        true
                    }
                } ?: false
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun updateDigest(input: java.io.InputStream, digest: MessageDigest, buffer: ByteArray) {
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            digest.update(buffer, 0, read)
        }
    }

    private fun copyStream(input: java.io.InputStream, output: FileOutputStream, buffer: ByteArray) {
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
        }
        output.flush()
    }

    companion object {
        private const val HISTORY_IMAGES_DIR = "history_images"

        fun extensionForMime(mimeType: String?): String = when (mimeType?.lowercase()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }

        fun buildSafeFileName(sha256Hex: String, extension: String): String {
            val cleanPrefix = sha256Hex.lowercase().filter { it in '0'..'9' || it in 'a'..'f' }.take(16)
            val safeExt = extension.lowercase().filter { it in 'a'..'z' }.ifBlank { "jpg" }
            return "img_${cleanPrefix.ifBlank { "unknown" }}.$safeExt"
        }
    }
}
