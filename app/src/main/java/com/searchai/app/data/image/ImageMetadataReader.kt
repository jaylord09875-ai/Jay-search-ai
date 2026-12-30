package com.searchai.app.data.image

import android.content.ContentResolver
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import java.util.Locale

/**
 * Reads available image metadata from a content URI without allocating full pixel memory.
 *
 * Unavailable fields remain null and are never inferred.
 */
class ImageMetadataReader(
    private val context: Context,
) {
    private val contentResolver: ContentResolver
        get() = context.contentResolver

    fun readMetadata(
        uri: Uri,
        source: ImageSource,
    ): SelectedImageMetadata {
        val (displayName, queriedSize) = queryOpenableColumns(uri)
        val mimeType = readMimeType(uri)
        val resolvedSize = queriedSize ?: readAssetSize(uri)
        val rawDimensions = readRawDimensions(uri)
        val orientationDegrees = readExifOrientationDegrees(uri)

        val effectiveDims = if (rawDimensions != null) {
            ImageProcessor.effectiveDimensions(
                width = rawDimensions.first,
                height = rawDimensions.second,
                orientationDegrees = orientationDegrees,
            )
        } else {
            null
        }

        val aspectRatio = effectiveDims?.let { (w, h) ->
            ImageProcessor.calculateAspectRatio(w, h)
        }

        return SelectedImageMetadata(
            uriString = uri.toString(),
            fileName = displayName ?: uri.lastPathSegment?.takeIf { it.isNotBlank() && source == ImageSource.CAMERA },
            mimeType = mimeType,
            formatLabel = detectFormatLabel(mimeType),
            sizeBytes = resolvedSize,
            formattedSize = formatFileSize(resolvedSize),
            widthPx = effectiveDims?.first,
            heightPx = effectiveDims?.second,
            orientationDegrees = orientationDegrees,
            aspectRatio = aspectRatio,
            source = source,
        )
    }

    private fun queryOpenableColumns(uri: Uri): Pair<String?, Long?> {
        return try {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null to null
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                val name = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
                val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    cursor.getLong(sizeIndex).takeIf { it >= 0L }
                } else {
                    null
                }
                name to size
            } ?: (null to null)
        } catch (_: Exception) {
            null to null
        }
    }

    private fun readMimeType(uri: Uri): String? {
        return try {
            contentResolver.getType(uri)?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private fun readAssetSize(uri: Uri): Long? {
        return try {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length.takeIf { it >= 0L }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun readRawDimensions(uri: Uri): Pair<Int, Int>? {
        return try {
            contentResolver.openInputStream(uri)?.use { stream ->
                val options = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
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

    private fun readExifOrientationDegrees(uri: Uri): Int? {
        return try {
            contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val rawOrientation = exif.getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_UNDEFINED,
                )
                ImageProcessor.orientationToDegrees(rawOrientation)
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        fun detectFormatLabel(mimeType: String?): String? {
            return when (mimeType?.lowercase(Locale.US)) {
                "image/jpeg", "image/jpg" -> "JPEG"
                "image/png" -> "PNG"
                "image/webp" -> "WEBP"
                "image/heif" -> "HEIF"
                "image/heic" -> "HEIC"
                else -> null
            }
        }

        fun formatFileSize(bytes: Long?): String? {
            if (bytes == null || bytes < 0L) return null
            return when {
                bytes < 1024L -> "$bytes B"
                bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
                else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
            }
        }
    }
}
