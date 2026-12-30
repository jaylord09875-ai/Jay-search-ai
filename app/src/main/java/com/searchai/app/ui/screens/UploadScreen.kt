package com.searchai.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.searchai.app.data.image.ImageSource
import com.searchai.app.ui.components.DetailInfoRow
import com.searchai.app.ui.components.ErrorBanner
import com.searchai.app.ui.components.ImagePreviewCard
import com.searchai.app.ui.components.PrimaryButton
import com.searchai.app.ui.components.SearchAIAppBar
import com.searchai.app.ui.components.SecondaryButton
import com.searchai.app.ui.theme.SearchAiTheme
import com.searchai.app.ui.theme.SearchAiThemeTokens

@Composable
fun UploadScreen(
    uploadUiState: ImageUploadUiModel,
    onBackClick: () -> Unit,
    onGalleryLaunching: () -> Unit,
    onGalleryImagePicked: (android.net.Uri?) -> Unit,
    onPrepareCameraUri: () -> android.net.Uri?,
    onCameraCaptureResult: (Boolean) -> Unit,
    onCameraUnavailable: (String) -> Unit,
    onPickerError: (String) -> Unit,
    onRemoveImageClick: () -> Unit,
    onContinueClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = SearchAiThemeTokens.spacing
    val context = LocalContext.current
    val metadata = uploadUiState.metadata

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        onGalleryImagePicked(uri)
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        onCameraCaptureResult(success)
    }

    val launchGallery: () -> Unit = {
        try {
            onGalleryLaunching()
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        } catch (_: ActivityNotFoundException) {
            onPickerError("Photo Picker is unavailable on this device.")
        } catch (_: Exception) {
            onPickerError("Unable to open gallery right now.")
        }
    }

    val launchCamera: () -> Unit = {
        val captureIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        val hasCameraApp = captureIntent.resolveActivity(context.packageManager) != null
        if (!hasCameraApp) {
            onCameraUnavailable("No camera application is available on this device.")
        } else {
            val destinationUri = onPrepareCameraUri()
            if (destinationUri != null) {
                try {
                    takePictureLauncher.launch(destinationUri)
                } catch (_: ActivityNotFoundException) {
                    onCameraUnavailable("No camera application could handle this request.")
                } catch (_: SecurityException) {
                    onCameraUnavailable("Camera capture was blocked by a permission error.")
                } catch (_: Exception) {
                    onCameraUnavailable("Unable to launch the camera application.")
                }
            }
        }
    }

    val statusSubtitle = when (uploadUiState.status) {
        UploadFlowStatus.IMAGE_VALIDATING -> "Validating image format and integrity…"
        UploadFlowStatus.PROCESSING -> "Preparing orientation-corrected preview…"
        UploadFlowStatus.IMAGE_SELECTED -> "Reading image metadata…"
        UploadFlowStatus.IMAGE_READY -> metadata?.let {
            listOfNotNull(it.formatLabel, it.resolutionLabel, it.formattedSize).joinToString(" · ")
        }
        else -> null
    }

    Column(modifier = modifier.fillMaxSize()) {
        SearchAIAppBar(
            title = "Upload Image",
            onBackClick = onBackClick,
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = spacing.screenHorizontal,
                vertical = spacing.md,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            if (uploadUiState.errorMessage != null) {
                item(key = "error_banner") {
                    ErrorBanner(message = uploadUiState.errorMessage)
                }
            }

            item(key = "preview") {
                ImagePreviewCard(
                    emptyMessage = "Select an image to begin your analysis.",
                    selectedFileName = metadata?.fileName,
                    selectedMetadataLabel = statusSubtitle ?: "Supported formats: JPG, PNG, WEBP, HEIF",
                    previewBitmap = uploadUiState.previewBitmap,
                    isLoading = uploadUiState.isPreviewLoading,
                    errorMessage = if (uploadUiState.previewBitmap == null) uploadUiState.errorMessage else null,
                    heightDp = 280,
                )
            }

            item(key = "picker_buttons") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    PrimaryButton(
                        text = if (uploadUiState.hasValidImage) "Replace Image" else "Gallery",
                        leadingIcon = if (uploadUiState.hasValidImage) {
                            Icons.Outlined.SwapHoriz
                        } else {
                            Icons.Outlined.PhotoLibrary
                        },
                        enabled = !uploadUiState.isBusy,
                        onClick = launchGallery,
                        modifier = Modifier.weight(1f),
                    )
                    SecondaryButton(
                        text = if (uploadUiState.imageSource == ImageSource.CAMERA && uploadUiState.hasValidImage) {
                            "Retake"
                        } else {
                            "Camera"
                        },
                        leadingIcon = if (uploadUiState.imageSource == ImageSource.CAMERA && uploadUiState.hasValidImage) {
                            Icons.Outlined.Refresh
                        } else {
                            Icons.Outlined.CameraAlt
                        },
                        enabled = !uploadUiState.isBusy,
                        onClick = launchCamera,
                        modifier = Modifier.weight(0.9f),
                    )
                }
            }

            item(key = "image_info") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.cardPadding),
                    ) {
                        Text(
                            text = "Image Information",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(spacing.xs))
                        DetailInfoRow(
                            label = "File Name",
                            value = metadata?.fileName ?: "Unavailable",
                        )
                        DetailInfoRow(
                            label = "Format",
                            value = metadata?.formatLabel ?: metadata?.mimeType ?: "—",
                        )
                        DetailInfoRow(
                            label = "Width",
                            value = metadata?.widthPx?.let { "$it px" } ?: "—",
                        )
                        DetailInfoRow(
                            label = "Height",
                            value = metadata?.heightPx?.let { "$it px" } ?: "—",
                        )
                        DetailInfoRow(
                            label = "File Size",
                            value = metadata?.formattedSize ?: "—",
                        )
                        DetailInfoRow(
                            label = "Orientation",
                            value = metadata?.orientationDegrees?.let { "${it}°" } ?: "—",
                        )
                        DetailInfoRow(
                            label = "Source",
                            value = uploadUiState.imageSource?.label ?: "—",
                        )
                    }
                }
            }

            item(key = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    SecondaryButton(
                        text = "Remove Image",
                        leadingIcon = Icons.Outlined.DeleteOutline,
                        onClick = onRemoveImageClick,
                        enabled = uploadUiState.hasValidImage || uploadUiState.previewBitmap != null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PrimaryButton(
                        text = "Continue to Analysis",
                        leadingIcon = Icons.AutoMirrored.Rounded.ArrowForward,
                        onClick = onContinueClick,
                        enabled = uploadUiState.hasValidImage && !uploadUiState.isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0E0F14)
@Composable
private fun UploadScreenPreview() {
    SearchAiTheme(darkTheme = true) {
        UploadScreen(
            uploadUiState = ImageUploadUiModel(),
            onBackClick = {},
            onGalleryLaunching = {},
            onGalleryImagePicked = {},
            onPrepareCameraUri = { null },
            onCameraCaptureResult = {},
            onCameraUnavailable = {},
            onPickerError = {},
            onRemoveImageClick = {},
            onContinueClick = {},
        )
    }
}
