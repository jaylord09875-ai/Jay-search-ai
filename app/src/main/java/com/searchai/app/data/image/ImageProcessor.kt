package com.searchai.app.data.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Reusable, memory-efficient image processing utilities preparing preview and temporary
 * processing assets while strictly preserving the original image untouched.
 *
 * Does NOT perform AI-specific preprocessing (model runtime preprocessing is deferred).
 */
class ImageProcessor(
    private val context: Context,
    private val storageManager: ImageStorageManager,
) {
    /**
     * Decodes a memory-safe, EXIF-orientation-corrected bitmap bounded by [maxDimension].
     */
    fun decodeSampledBitmap(
        uri: Uri,
        maxDimension: Int = DEFAULT_PREVIEW_MAX_DIM,
        orientationDegrees: Int? = null,
    ): Bitmap? {
        val bounds = decodeBounds(uri) ?: return null
        val sampleSize = calculateInSampleSize(
            srcWidth = bounds.first,
            srcHeight = bounds.second,
            reqWidth = maxDimension,
            reqHeight = maxDimension,
        )

        val sampled = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeStream(stream, null, options)
            }
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        } ?: return null

        val degrees = orientationDegrees ?: 0
        val rotated = if (degrees != 0) {
            applyRotation(sampled, degrees)
        } else {
            sampled
        }

        val (targetW, targetH) = calculateScaledDimensions(rotated.width, rotated.height, maxDimension)
        return if (targetW < rotated.width || targetH < rotated.height) {
            val scaled = Bitmap.createScaledBitmap(rotated, targetW, targetH, true)
            if (scaled !== rotated) {
                rotated.recycle()
            }
            scaled
        } else {
            rotated
        }
    }

    /**
     * Prepares memory-safe preview and temporary processing image files in app-specific cache.
     * Original user image files are never modified.
     */
    fun preparePreviewAndProcessingFiles(
        uri: Uri,
        metadata: SelectedImageMetadata,
        maxPreviewDim: Int = DEFAULT_PREVIEW_MAX_DIM,
        maxProcessingDim: Int = DEFAULT_PROCESSING_MAX_DIM,
    ): Result<PreparedImage> {
        val previewBitmap = decodeSampledBitmap(
            uri = uri,
            maxDimension = maxPreviewDim,
            orientationDegrees = metadata.orientationDegrees,
        ) ?: return Result.failure(IllegalStateException("Failed to decode image for preview."))

        val previewFile = storageManager.createTempImageFile(prefix = "preview").getOrElse { error ->
            previewBitmap.recycle()
            return Result.failure(error)
        }

        val savedPreview = writeBitmapAsJpeg(previewBitmap, previewFile, quality = PREVIEW_JPEG_QUALITY)
        if (!savedPreview) {
            previewBitmap.recycle()
            storageManager.deleteTempFileIfOwned(previewFile.absolutePath)
            return Result.failure(IllegalStateException("Failed to save preview image."))
        }

        val processingFile = storageManager.createTempImageFile(prefix = "proc").getOrElse { error ->
            previewBitmap.recycle()
            storageManager.deleteTempFileIfOwned(previewFile.absolutePath)
            return Result.failure(error)
        }

        val (procW, procH) = calculateScaledDimensions(
            previewBitmap.width,
            previewBitmap.height,
            maxProcessingDim,
        )
        val processingBitmap = if (procW < previewBitmap.width || procH < previewBitmap.height) {
            Bitmap.createScaledBitmap(previewBitmap, procW, procH, true)
        } else {
            previewBitmap
        }

        val savedProcessing = writeBitmapAsJpeg(processingBitmap, processingFile, quality = PROCESSING_JPEG_QUALITY)
        if (processingBitmap !== previewBitmap) {
            processingBitmap.recycle()
        }
        previewBitmap.recycle()

        if (!savedProcessing) {
            storageManager.deleteTempFileIfOwned(previewFile.absolutePath)
            storageManager.deleteTempFileIfOwned(processingFile.absolutePath)
            return Result.failure(IllegalStateException("Failed to prepare temporary processing image."))
        }

        return Result.success(
            PreparedImage(
                originalUriString = metadata.uriString,
                metadata = metadata,
                previewFilePath = previewFile.absolutePath,
                processingFilePath = processingFile.absolutePath,
            ),
        )
    }

    /**
     * Loads the bounded preview bitmap back from app-specific cache for Compose display.
     */
    fun loadPreviewBitmap(path: String?, maxDimension: Int = DEFAULT_PREVIEW_MAX_DIM): Bitmap? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(
                    boundsOpts.outWidth,
                    boundsOpts.outHeight,
                    maxDimension,
                    maxDimension,
                )
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: OutOfMemoryError) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeBounds(uri: Uri): Pair<Int, Int>? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(stream, null, options)
                if (options.outWidth > 0 && options.outHeight > 0) {
                    options.outWidth to options.outHeight
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun applyRotation(bitmap: Bitmap, degrees: Int): Bitmap {
        return try {
            val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) {
                bitmap.recycle()
            }
            rotated
        } catch (_: OutOfMemoryError) {
            bitmap
        }
    }

    private fun writeBitmapAsJpeg(bitmap: Bitmap, file: File, quality: Int): Boolean {
        return try {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        const val DEFAULT_PREVIEW_MAX_DIM: Int = 1280
        const val DEFAULT_PROCESSING_MAX_DIM: Int = 1024
        private const val PREVIEW_JPEG_QUALITY: Int = 88
        private const val PROCESSING_JPEG_QUALITY: Int = 90

        fun calculateInSampleSize(
            srcWidth: Int,
            srcHeight: Int,
            reqWidth: Int,
            reqHeight: Int,
        ): Int {
            var inSampleSize = 1
            if (srcHeight > reqHeight || srcWidth > reqWidth) {
                val halfHeight = srcHeight / 2
                val halfWidth = srcWidth / 2
                while ((halfHeight / inSampleSize) >= reqHeight &&
                    (halfWidth / inSampleSize) >= reqWidth
                ) {
                    inSampleSize *= 2
                }
            }
            return inSampleSize.coerceAtLeast(1)
        }

        fun calculateScaledDimensions(
            srcWidth: Int,
            srcHeight: Int,
            maxDimension: Int,
        ): Pair<Int, Int> {
            if (srcWidth <= 0 || srcHeight <= 0 || maxDimension <= 0) {
                return srcWidth.coerceAtLeast(0) to srcHeight.coerceAtLeast(0)
            }
            val largest = max(srcWidth, srcHeight)
            if (largest <= maxDimension) {
                return srcWidth to srcHeight
            }
            val scale = maxDimension.toFloat() / largest.toFloat()
            val targetW = (srcWidth * scale).roundToInt().coerceAtLeast(1)
            val targetH = (srcHeight * scale).roundToInt().coerceAtLeast(1)
            return targetW to targetH
        }

        fun calculateAspectRatio(width: Int, height: Int): Float? {
            if (width <= 0 || height <= 0) return null
            return width.toFloat() / height.toFloat()
        }

        fun orientationToDegrees(exifOrientation: Int): Int? = when (exifOrientation) {
            ExifInterface.ORIENTATION_NORMAL -> 0
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> null
        }

        fun effectiveDimensions(
            width: Int,
            height: Int,
            orientationDegrees: Int?,
        ): Pair<Int, Int> {
            return if (orientationDegrees == 90 || orientationDegrees == 270) {
                height to width
            } else {
                width to height
            }
        }
    }
}
