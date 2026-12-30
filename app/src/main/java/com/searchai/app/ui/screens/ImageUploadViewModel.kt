package com.searchai.app.ui.screens

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.searchai.app.data.image.ImageMetadataReader
import com.searchai.app.data.image.ImageProcessor
import com.searchai.app.data.image.ImageSource
import com.searchai.app.data.image.ImageStorageManager
import com.searchai.app.data.image.ImageValidationResult
import com.searchai.app.data.image.ImageValidator
import com.searchai.app.data.image.InsufficientStorageException
import com.searchai.app.data.image.PreparedImage
import com.searchai.app.data.image.SelectedImageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Explicit lifecycle states for the Step 3 image upload and preparation pipeline.
 */
enum class UploadFlowStatus {
    IDLE,
    IMAGE_SELECTING,
    IMAGE_SELECTED,
    IMAGE_VALIDATING,
    IMAGE_READY,
    PROCESSING,
    ERROR,
}

/**
 * UI state managed by [ImageUploadViewModel].
 */
@Immutable
data class ImageUploadUiModel(
    val status: UploadFlowStatus = UploadFlowStatus.IDLE,
    val selectedUri: String? = null,
    val metadata: SelectedImageMetadata? = null,
    val imageSource: ImageSource? = null,
    val previewFilePath: String? = null,
    val processingFilePath: String? = null,
    val previewBitmap: Bitmap? = null,
    val isPreviewLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val pendingCameraUri: String? = null,
) {
    val hasValidImage: Boolean
        get() = status == UploadFlowStatus.IMAGE_READY && selectedUri != null && metadata != null

    val isBusy: Boolean
        get() = status == UploadFlowStatus.IMAGE_VALIDATING ||
            status == UploadFlowStatus.PROCESSING ||
            status == UploadFlowStatus.IMAGE_SELECTING
}

/**
 * Manages gallery selection, camera capture, validation, EXIF-aware preview generation,
 * and temporary app-specific storage cleanup on background threads.
 */
class ImageUploadViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val storageManager = ImageStorageManager(application)
    private val metadataReader = ImageMetadataReader(application)
    private val validator = ImageValidator(application, metadataReader)
    private val processor = ImageProcessor(application, storageManager)

    private val _uiState = MutableStateFlow(ImageUploadUiModel())
    val uiState: StateFlow<ImageUploadUiModel> = _uiState.asStateFlow()

    private var activeJob: Job? = null
    private var previousStatusBeforeSelection: UploadFlowStatus = UploadFlowStatus.IDLE

    fun onGalleryPickerLaunching() {
        previousStatusBeforeSelection = _uiState.value.status
        _uiState.update {
            it.copy(
                status = UploadFlowStatus.IMAGE_SELECTING,
                errorMessage = null,
            )
        }
    }

    /**
     * Handles the URI returned by [androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia].
     */
    fun onGalleryImagePicked(uri: Uri?) {
        if (uri == null) {
            restoreAfterCancelledSelection("Image selection cancelled.")
            return
        }

        // Safely attempt persistent read access when offered by the system picker.
        tryPersistReadPermission(uri)

        processIncomingImage(uri = uri, source = ImageSource.GALLERY)
    }

    /**
     * Creates a secure FileProvider destination URI for TakePicture camera capture.
     */
    fun prepareCameraCaptureUri(): Uri? {
        previousStatusBeforeSelection = _uiState.value.status
        return storageManager.createCameraCaptureTarget().fold(
            onSuccess = { target ->
                _uiState.update {
                    it.copy(
                        status = UploadFlowStatus.IMAGE_SELECTING,
                        pendingCameraUri = target.contentUri.toString(),
                        errorMessage = null,
                    )
                }
                target.contentUri
            },
            onFailure = { error ->
                val message = when (error) {
                    is InsufficientStorageException -> error.message
                        ?: "Insufficient storage space to capture a photo."
                    else -> "Unable to prepare camera capture storage."
                }
                _uiState.update {
                    it.copy(
                        status = UploadFlowStatus.ERROR,
                        errorMessage = message,
                        pendingCameraUri = null,
                    )
                }
                null
            },
        )
    }

    /**
     * Handles completion or cancellation of [androidx.activity.result.contract.ActivityResultContracts.TakePicture].
     */
    fun onCameraCaptureResult(success: Boolean) {
        val pendingUriString = _uiState.value.pendingCameraUri
        _uiState.update { it.copy(pendingCameraUri = null) }

        if (!success || pendingUriString.isNullOrBlank()) {
            storageManager.deleteCameraFile(pendingUriString)
            restoreAfterCancelledSelection("Camera capture cancelled.")
            return
        }

        val uri = try {
            Uri.parse(pendingUriString)
        } catch (_: Exception) {
            storageManager.deleteCameraFile(pendingUriString)
            _uiState.update {
                it.copy(
                    status = UploadFlowStatus.ERROR,
                    errorMessage = "Captured image reference was invalid.",
                )
            }
            return
        }

        processIncomingImage(uri = uri, source = ImageSource.CAMERA)
    }

    fun onCameraUnavailable(reason: String = "No camera app is available on this device.") {
        val pending = _uiState.value.pendingCameraUri
        storageManager.deleteCameraFile(pending)
        _uiState.update {
            it.copy(
                status = UploadFlowStatus.ERROR,
                pendingCameraUri = null,
                errorMessage = reason,
            )
        }
    }

    fun onPickerError(message: String) {
        _uiState.update {
            it.copy(
                status = UploadFlowStatus.ERROR,
                errorMessage = message,
            )
        }
    }

    /**
     * Clears the selected image, metadata, and any app-owned temporary files.
     * Never deletes original gallery files.
     */
    fun removeSelectedImage() {
        activeJob?.cancel()
        val old = _uiState.value
        _uiState.value = ImageUploadUiModel(infoMessage = "Image removed.")

        viewModelScope.launch(Dispatchers.IO) {
            storageManager.deleteTempFileIfOwned(old.previewFilePath)
            storageManager.deleteTempFileIfOwned(old.processingFilePath)
            if (old.imageSource == ImageSource.CAMERA) {
                storageManager.deleteCameraFile(old.selectedUri)
            }
            storageManager.deleteCameraFile(old.pendingCameraUri)
        }
    }

    fun consumeInfoMessage() {
        _uiState.update { it.copy(infoMessage = null) }
    }

    fun clearError() {
        _uiState.update { state ->
            state.copy(
                errorMessage = null,
                status = if (state.metadata != null && state.previewBitmap != null) {
                    UploadFlowStatus.IMAGE_READY
                } else {
                    UploadFlowStatus.IDLE
                },
            )
        }
    }

    /**
     * Validates an image URI and prepares bounded preview & temporary processing files on Dispatchers.IO.
     */
    private fun processIncomingImage(uri: Uri, source: ImageSource) {
        activeJob?.cancel()
        val previous = _uiState.value

        activeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    status = UploadFlowStatus.IMAGE_SELECTED,
                    selectedUri = uri.toString(),
                    imageSource = source,
                    isPreviewLoading = true,
                    errorMessage = null,
                )
            }

            _uiState.update { it.copy(status = UploadFlowStatus.IMAGE_VALIDATING) }

            val validationResult = try {
                withContext(Dispatchers.IO) {
                    validator.validate(uri.toString(), source)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        status = UploadFlowStatus.ERROR,
                        isPreviewLoading = false,
                        errorMessage = "An unexpected error occurred while validating the image.",
                    )
                }
                return@launch
            }

            when (validationResult) {
                is ImageValidationResult.Invalid -> {
                    if (source == ImageSource.CAMERA) {
                        withContext(Dispatchers.IO) {
                            storageManager.deleteCameraFile(uri.toString())
                        }
                    }
                    _uiState.update {
                        it.copy(
                            status = UploadFlowStatus.ERROR,
                            selectedUri = null,
                            metadata = null,
                            imageSource = null,
                            previewBitmap = null,
                            previewFilePath = null,
                            processingFilePath = null,
                            isPreviewLoading = false,
                            errorMessage = validationResult.userMessage,
                        )
                    }
                }

                is ImageValidationResult.Valid -> {
                    _uiState.update {
                        it.copy(
                            status = UploadFlowStatus.PROCESSING,
                            metadata = validationResult.metadata,
                        )
                    }

                    val preparedResult: Result<PreparedImage> = withContext(Dispatchers.IO) {
                        processor.preparePreviewAndProcessingFiles(
                            uri = uri,
                            metadata = validationResult.metadata,
                        )
                    }

                    preparedResult.fold(
                        onSuccess = { prepared ->
                            val previewBitmap = withContext(Dispatchers.IO) {
                                processor.loadPreviewBitmap(prepared.previewFilePath)
                            }

                            if (previewBitmap == null) {
                                withContext(Dispatchers.IO) {
                                    storageManager.deleteTempFileIfOwned(prepared.previewFilePath)
                                    storageManager.deleteTempFileIfOwned(prepared.processingFilePath)
                                }
                                _uiState.update {
                                    it.copy(
                                        status = UploadFlowStatus.ERROR,
                                        isPreviewLoading = false,
                                        errorMessage = "Could not load image preview safely.",
                                    )
                                }
                                return@launch
                            }

                            // Update UI state before cleaning up old app-owned temporary files.
                            _uiState.update {
                                it.copy(
                                    status = UploadFlowStatus.IMAGE_READY,
                                    selectedUri = prepared.originalUriString,
                                    metadata = prepared.metadata,
                                    imageSource = source,
                                    previewFilePath = prepared.previewFilePath,
                                    processingFilePath = prepared.processingFilePath,
                                    previewBitmap = previewBitmap,
                                    isPreviewLoading = false,
                                    errorMessage = null,
                                    infoMessage = "Image ready for analysis.",
                                )
                            }

                            withContext(Dispatchers.IO) {
                                val keep = setOfNotNull(
                                    prepared.previewFilePath,
                                    prepared.processingFilePath,
                                )
                                if (previous.previewFilePath != null && previous.previewFilePath !in keep) {
                                    storageManager.deleteTempFileIfOwned(previous.previewFilePath)
                                }
                                if (previous.processingFilePath != null && previous.processingFilePath !in keep) {
                                    storageManager.deleteTempFileIfOwned(previous.processingFilePath)
                                }
                                if (previous.imageSource == ImageSource.CAMERA &&
                                    previous.selectedUri != prepared.originalUriString
                                ) {
                                    storageManager.deleteCameraFile(previous.selectedUri)
                                }
                                storageManager.cleanupStaleTempFiles(keep)
                            }
                        },
                        onFailure = { error ->
                            if (source == ImageSource.CAMERA) {
                                withContext(Dispatchers.IO) {
                                    storageManager.deleteCameraFile(uri.toString())
                                }
                            }
                            val msg = when (error) {
                                is InsufficientStorageException -> error.message
                                    ?: "Insufficient storage space to prepare image."
                                else -> "Failed to prepare this image for preview."
                            }
                            _uiState.update {
                                it.copy(
                                    status = UploadFlowStatus.ERROR,
                                    isPreviewLoading = false,
                                    previewBitmap = null,
                                    errorMessage = msg,
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    private fun restoreAfterCancelledSelection(message: String) {
        _uiState.update { state ->
            val fallbackStatus = if (state.metadata != null && state.previewBitmap != null) {
                UploadFlowStatus.IMAGE_READY
            } else if (previousStatusBeforeSelection == UploadFlowStatus.ERROR && state.errorMessage != null) {
                UploadFlowStatus.ERROR
            } else {
                UploadFlowStatus.IDLE
            }
            state.copy(
                status = fallbackStatus,
                isPreviewLoading = false,
                infoMessage = message,
            )
        }
    }

    private fun tryPersistReadPermission(uri: Uri) {
        try {
            getApplication<Application>().contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // Standard for non-persistable Photo Picker URIs; app cache preview keeps access valid.
        } catch (_: IllegalArgumentException) {
            // Ignored safely.
        }
    }

    override fun onCleared() {
        activeJob?.cancel()
        val state = _uiState.value
        storageManager.deleteTempFileIfOwned(state.previewFilePath)
        storageManager.deleteTempFileIfOwned(state.processingFilePath)
        if (state.imageSource == ImageSource.CAMERA) {
            storageManager.deleteCameraFile(state.selectedUri)
        }
        storageManager.deleteCameraFile(state.pendingCameraUri)
        super.onCleared()
    }
}
