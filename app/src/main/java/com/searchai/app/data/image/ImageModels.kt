package com.searchai.app.data.image

import androidx.compose.runtime.Immutable

/**
 * Origin of a user-selected image.
 */
enum class ImageSource(val label: String) {
    GALLERY("Gallery"),
    CAMERA("Camera"),
}

/**
 * Explicit error categories returned safely without crashing the app.
 */
enum class ImageErrorType {
    INVALID_URI,
    FILE_NOT_FOUND,
    PERMISSION_DENIED,
    EMPTY_DATA,
    UNSUPPORTED_FORMAT,
    FILE_TOO_LARGE,
    INVALID_DIMENSIONS,
    CORRUPTED_DATA,
    DECODE_FAILED,
    INSUFFICIENT_STORAGE,
    CAMERA_UNAVAILABLE,
    CAMERA_FAILED,
    UNEXPECTED,
}

/**
 * Metadata extracted safely from an image URI.
 * Missing attributes remain null and are never inferred.
 */
@Immutable
data class SelectedImageMetadata(
    val uriString: String,
    val fileName: String? = null,
    val mimeType: String? = null,
    val formatLabel: String? = null,
    val sizeBytes: Long? = null,
    val formattedSize: String? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val orientationDegrees: Int? = null,
    val aspectRatio: Float? = null,
    val source: ImageSource,
) {
    val resolutionLabel: String?
        get() = if (widthPx != null && heightPx != null) {
            "${widthPx} × ${heightPx} px"
        } else {
            null
        }
}

/**
 * Result of validating a selected image URI and payload.
 */
sealed interface ImageValidationResult {
    data class Valid(val metadata: SelectedImageMetadata) : ImageValidationResult
    data class Invalid(
        val errorType: ImageErrorType,
        val userMessage: String,
    ) : ImageValidationResult
}

/**
 * Safe references to prepared app-specific preview and temporary processing images.
 * Original gallery images are never overwritten or deleted.
 */
@Immutable
data class PreparedImage(
    val originalUriString: String,
    val metadata: SelectedImageMetadata,
    val previewFilePath: String? = null,
    val processingFilePath: String? = null,
)

/**
 * Thrown internally when app-specific storage does not have enough free space.
 */
class InsufficientStorageException(message: String) : Exception(message)
