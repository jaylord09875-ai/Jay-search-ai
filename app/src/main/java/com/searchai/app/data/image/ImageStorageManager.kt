package com.searchai.app.data.image

import android.content.Context
import android.net.Uri
import android.os.StatFs
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Safe app-specific storage manager for camera capture targets, previews, and temporary files.
 *
 * Never deletes or modifies user-owned gallery images.
 */
class ImageStorageManager(
    private val context: Context,
) {
    private val cameraDir: File
        get() = File(context.cacheDir, CAMERA_SUBDIR).apply { if (!exists()) mkdirs() }

    private val processingDir: File
        get() = File(context.cacheDir, PROCESSING_SUBDIR).apply { if (!exists()) mkdirs() }

    val fileProviderAuthority: String
        get() = "${context.packageName}.fileprovider"

    /**
     * Checks available usable space in app cache before writing temporary files.
     */
    fun hasSufficientStorage(requiredBytes: Long = MIN_FREE_SPACE_BYTES): Boolean {
        return try {
            val target = context.cacheDir.apply { if (!exists()) mkdirs() }
            val stat = StatFs(target.absolutePath)
            stat.availableBytes >= requiredBytes
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Creates a unique temporary camera capture file and returns both the file and FileProvider URI.
     */
    fun createCameraCaptureTarget(): Result<CameraCaptureTarget> {
        if (!hasSufficientStorage(MIN_FREE_SPACE_BYTES)) {
            return Result.failure(
                InsufficientStorageException("Insufficient storage space to capture a photo."),
            )
        }
        return try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val suffix = UUID.randomUUID().toString().take(6)
            val file = File(cameraDir, "SEARCH_AI_${timestamp}_${suffix}.jpg")
            if (!file.createNewFile() && !file.exists()) {
                return Result.failure(IOException("Unable to create camera capture file."))
            }
            val uri = FileProvider.getUriForFile(context, fileProviderAuthority, file)
            Result.success(CameraCaptureTarget(file = file, contentUri = uri))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Creates a unique temporary preview or processing output file in app-specific cache.
     */
    fun createTempImageFile(prefix: String, extension: String = "jpg"): Result<File> {
        if (!hasSufficientStorage(MIN_FREE_SPACE_BYTES)) {
            return Result.failure(
                InsufficientStorageException("Insufficient storage space to prepare image preview."),
            )
        }
        return try {
            val suffix = UUID.randomUUID().toString().take(8)
            val file = File(processingDir, "${prefix}_${System.currentTimeMillis()}_${suffix}.$extension")
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Safely deletes a specific app-owned temporary file if it resides inside app cache.
     */
    fun deleteTempFileIfOwned(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            val file = File(path).canonicalFile
            val cacheRoot = context.cacheDir.canonicalFile
            if (file.path.startsWith(cacheRoot.path) && file.exists()) {
                file.delete()
            }
        } catch (_: Exception) {
            // Ignore cleanup failure safely.
        }
    }

    /**
     * Safely deletes a specific camera capture file inside app-specific camera cache.
     */
    fun deleteCameraFile(uriString: String?) {
        if (uriString.isNullOrBlank()) return
        try {
            val uri = Uri.parse(uriString)
            if (uri.authority != fileProviderAuthority) return
            val name = uri.lastPathSegment ?: return
            val candidate = File(cameraDir, name).canonicalFile
            if (candidate.path.startsWith(cameraDir.canonicalPath) && candidate.exists()) {
                candidate.delete()
            }
        } catch (_: Exception) {
            // Ignore cleanup failure safely.
        }
    }

    /**
     * Removes stale temporary processing files while preserving active paths.
     */
    fun cleanupStaleTempFiles(keepPaths: Set<String> = emptySet()) {
        val normalizedKeep = keepPaths.mapNotNull {
            runCatching { File(it).canonicalPath }.getOrNull()
        }.toSet()

        try {
            processingDir.listFiles()?.forEach { file ->
                val canonical = runCatching { file.canonicalPath }.getOrNull()
                if (canonical != null && canonical !in normalizedKeep) {
                    file.delete()
                }
            }
        } catch (_: Exception) {
            // Ignore cleanup failure safely.
        }
    }

    data class CameraCaptureTarget(
        val file: File,
        val contentUri: Uri,
    )

    companion object {
        private const val CAMERA_SUBDIR = "camera_captures"
        private const val PROCESSING_SUBDIR = "processing_temp"
        const val MIN_FREE_SPACE_BYTES: Long = 10L * 1024L * 1024L // 10 MB safety buffer
    }
}
