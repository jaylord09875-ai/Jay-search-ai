package com.searchai.app.data.image

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Locale

/**
 * Validates selected image URIs across accessibility, readability, format, file size,
 * dimensions, non-empty payload, corruption checks, and downsampled decode verification.
 */
class ImageValidator(
    private val context: Context,
    private val metadataReader: ImageMetadataReader,
) {
    fun validate(uriString: String?, source: ImageSource): ImageValidationResult {
        if (uriString.isNullOrBlank()) {
            return ImageValidationResult.Invalid(
                ImageErrorType.INVALID_URI,
                "The selected image reference is empty or invalid.",
            )
        }

        val uri = try {
            Uri.parse(uriString)
        } catch (_: Exception) {
            return ImageValidationResult.Invalid(
                ImageErrorType.INVALID_URI,
                "The selected image link could not be read.",
            )
        }

        if (uri.scheme.isNullOrBlank()) {
            return ImageValidationResult.Invalid(
                ImageErrorType.INVALID_URI,
                "The selected image URI is unsupported.",
            )
        }

        // 1 & 2. URI accessibility + file readability + magic header check
        val headerBytes = ByteArray(16)
        val headerRead = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.read(headerBytes)
            } ?: return ImageValidationResult.Invalid(
                ImageErrorType.FILE_NOT_FOUND,
                "Unable to open the selected image file.",
            )
        } catch (_: SecurityException) {
            return ImageValidationResult.Invalid(
                ImageErrorType.PERMISSION_DENIED,
                "Permission to access this image was denied.",
            )
        } catch (_: FileNotFoundException) {
            return ImageValidationResult.Invalid(
                ImageErrorType.FILE_NOT_FOUND,
                "The selected image file could not be found.",
            )
        } catch (_: IOException) {
            return ImageValidationResult.Invalid(
                ImageErrorType.CORRUPTED_DATA,
                "The selected image file could not be read.",
            )
        } catch (_: Exception) {
            return ImageValidationResult.Invalid(
                ImageErrorType.UNEXPECTED,
                "An unexpected error occurred while opening the image.",
            )
        }

        // 7. Empty image data check
        if (headerRead <= 0) {
            return ImageValidationResult.Invalid(
                ImageErrorType.EMPTY_DATA,
                "The selected image file is empty.",
            )
        }

        // Read metadata safely
        val metadata = metadataReader.readMetadata(uri, source)

        // 3. Supported image format check (MIME type and/or magic bytes)
        val mimeSupported = isSupportedMimeType(metadata.mimeType)
        val detectedMagicMime = detectMimeFromMagicBytes(headerBytes, headerRead)
        if (!mimeSupported && detectedMagicMime == null) {
            return ImageValidationResult.Invalid(
                ImageErrorType.UNSUPPORTED_FORMAT,
                "Unsupported image format. Please choose a JPG, PNG, WEBP, or HEIF image.",
            )
        }

        // 4. File size check
        val sizeError = validateFileSize(metadata.sizeBytes)
        if (sizeError != null) {
            return sizeError
        }

        // 5. Image dimensions check
        val boundsError = validateDimensions(metadata.widthPx, metadata.heightPx)
        if (boundsError != null) {
            return boundsError
        }

        // 6 & 8. Verify a small downsampled decode actually succeeds (catches corrupted bodies)
        val decodedOk = verifySampledDecode(uri, metadata.widthPx!!, metadata.heightPx!!)
        if (!decodedOk) {
            return ImageValidationResult.Invalid(
                ImageErrorType.DECODE_FAILED,
                "This image appears corrupted or could not be decoded.",
            )
        }

        val resolvedMime = metadata.mimeType?.takeIf { isSupportedMimeType(it) } ?: detectedMagicMime
        val finalMetadata = metadata.copy(
            mimeType = resolvedMime,
            formatLabel = ImageMetadataReader.detectFormatLabel(resolvedMime),
        )

        return ImageValidationResult.Valid(finalMetadata)
    }

    private fun verifySampledDecode(uri: Uri, width: Int, height: Int): Boolean {
        var bitmap: android.graphics.Bitmap? = null
        return try {
            val sampleSize = ImageProcessor.calculateInSampleSize(
                srcWidth = width,
                srcHeight = height,
                reqWidth = DECODE_CHECK_MAX_DIM,
                reqHeight = DECODE_CHECK_MAX_DIM,
            )
            bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                }
                BitmapFactory.decodeStream(stream, null, options)
            }
            bitmap != null && bitmap.width > 0 && bitmap.height > 0
        } catch (_: OutOfMemoryError) {
            false
        } catch (_: Exception) {
            false
        } finally {
            bitmap?.recycle()
        }
    }

    companion object {
        const val MAX_FILE_SIZE_BYTES: Long = 50L * 1024L * 1024L // 50 MB
        const val MAX_IMAGE_DIMENSION_PX: Int = 16_384
        private const val DECODE_CHECK_MAX_DIM: Int = 256

        val SUPPORTED_MIME_TYPES: Set<String> = setOf(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp",
            "image/heif",
            "image/heic",
        )

        fun isSupportedMimeType(mimeType: String?): Boolean {
            if (mimeType.isNullOrBlank()) return false
            return mimeType.lowercase(Locale.US) in SUPPORTED_MIME_TYPES
        }

        fun detectMimeFromMagicBytes(bytes: ByteArray, count: Int = bytes.size): String? {
            if (count >= 3 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte()
            ) {
                return "image/jpeg"
            }
            if (count >= 8 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() &&
                bytes[3] == 0x47.toByte() &&
                bytes[4] == 0x0D.toByte() &&
                bytes[5] == 0x0A.toByte() &&
                bytes[6] == 0x1A.toByte() &&
                bytes[7] == 0x0A.toByte()
            ) {
                return "image/png"
            }
            if (count >= 12 &&
                bytes[0] == 'R'.code.toByte() &&
                bytes[1] == 'I'.code.toByte() &&
                bytes[2] == 'F'.code.toByte() &&
                bytes[3] == 'F'.code.toByte() &&
                bytes[8] == 'W'.code.toByte() &&
                bytes[9] == 'E'.code.toByte() &&
                bytes[10] == 'B'.code.toByte() &&
                bytes[11] == 'P'.code.toByte()
            ) {
                return "image/webp"
            }
            if (count >= 12 &&
                bytes[4] == 'f'.code.toByte() &&
                bytes[5] == 't'.code.toByte() &&
                bytes[6] == 'y'.code.toByte() &&
                bytes[7] == 'p'.code.toByte()
            ) {
                val brand = String(bytes, 8, 4, Charsets.US_ASCII)
                if (brand in setOf("heic", "heix", "hevc", "hevx", "mif1", "msf1")) {
                    return "image/heif"
                }
            }
            return null
        }

        fun validateFileSize(sizeBytes: Long?): ImageValidationResult.Invalid? {
            if (sizeBytes == null) return null
            if (sizeBytes <= 0L) {
                return ImageValidationResult.Invalid(
                    ImageErrorType.EMPTY_DATA,
                    "The selected image file is empty.",
                )
            }
            if (sizeBytes > MAX_FILE_SIZE_BYTES) {
                return ImageValidationResult.Invalid(
                    ImageErrorType.FILE_TOO_LARGE,
                    "This image exceeds the 50 MB limit. Please choose a smaller image.",
                )
            }
            return null
        }

        fun validateDimensions(widthPx: Int?, heightPx: Int?): ImageValidationResult.Invalid? {
            if (widthPx == null || heightPx == null || widthPx <= 0 || heightPx <= 0) {
                return ImageValidationResult.Invalid(
                    ImageErrorType.INVALID_DIMENSIONS,
                    "Could not read valid image dimensions. The file may be corrupted.",
                )
            }
            if (widthPx > MAX_IMAGE_DIMENSION_PX || heightPx > MAX_IMAGE_DIMENSION_PX) {
                return ImageValidationResult.Invalid(
                    ImageErrorType.INVALID_DIMENSIONS,
                    "Image resolution is too large to process safely on this device.",
                )
            }
            return null
        }
    }
}
