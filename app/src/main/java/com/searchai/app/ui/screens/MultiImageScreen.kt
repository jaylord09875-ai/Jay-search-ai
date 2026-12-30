package com.searchai.app.ui.screens

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.searchai.app.ai.analysis.AnalysisExecutionMode
import com.searchai.app.ai.model.ModelStatus
import com.searchai.app.domain.model.BatchImageItem
import com.searchai.app.domain.model.BatchItemStatus
import com.searchai.app.ui.components.EmptyStateView
import com.searchai.app.ui.components.ErrorBanner
import com.searchai.app.ui.components.InfoTag
import com.searchai.app.ui.components.LocalAiStatusPill
import com.searchai.app.ui.components.PrimaryButton
import com.searchai.app.ui.components.SearchAIAppBar
import com.searchai.app.ui.components.SecondaryButton
import com.searchai.app.ui.theme.BlueSecondary
import com.searchai.app.ui.theme.PurplePrimary
import com.searchai.app.ui.theme.SearchAiThemeTokens
import com.searchai.app.ui.theme.StatusError
import com.searchai.app.ui.theme.StatusPending
import com.searchai.app.ui.theme.StatusReady

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MultiImageScreen(
    state: MultiImageUiState,
    localAiState: LocalAiUiState,
    onBackClick: () -> Unit,
    onMultipleImagesPicked: (List<android.net.Uri>) -> Unit,
    onRequestReplaceImage: (String) -> Unit,
    onReplaceImagePicked: (android.net.Uri?) -> Unit,
    onRemoveImage: (String) -> Unit,
    onClearSelection: () -> Unit,
    onSelectAnalysisMode: (AnalysisExecutionMode) -> Unit,
    onStartBatchClick: () -> Unit,
    onResumeBatchClick: () -> Unit,
    onCancelBatchClick: () -> Unit,
    onCompareImagesClick: () -> Unit,
    onLoadModelClick: () -> Unit,
    onOpenModelManagement: () -> Unit,
    onRequestThumbnail: (String?) -> Unit,
    onPickerError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = SearchAiThemeTokens.spacing
    val maxItems = state.maxImagesAllowed.coerceAtLeast(2)

    val multiPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = maxItems),
    ) { uris ->
        onMultipleImagesPicked(uris)
    }

    val replacePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        onReplaceImagePicked(uri)
    }

    val launchMultiPicker: () -> Unit = {
        try {
            multiPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        } catch (_: ActivityNotFoundException) {
            onPickerError("Photo Picker is unavailable on this device.")
        } catch (_: Exception) {
            onPickerError("Unable to open multi-image picker right now.")
        }
    }

    val launchReplacePicker: (String) -> Unit = { itemId ->
        onRequestReplaceImage(itemId)
        try {
            replacePickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        } catch (_: Exception) {
            onPickerError("Unable to replace image right now.")
        }
    }

    val chunkedItems = state.items.chunked(2)

    Column(modifier = modifier.fillMaxSize()) {
        SearchAIAppBar(
            title = "Multi-Image Analysis",
            onBackClick = onBackClick,
            actions = {
                if (state.items.isNotEmpty() && !state.isBatchRunning) {
                    IconButton(onClick = onClearSelection) {
                        Icon(
                            imageVector = Icons.Outlined.ClearAll,
                            contentDescription = "Clear all selected images",
                        )
                    }
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = spacing.screenHorizontal,
                vertical = spacing.md,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            if (state.errorMessage != null) {
                item(key = "batch_error") {
                    ErrorBanner(message = state.errorMessage)
                }
            }

            // Control card
            item(key = "controls_card") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.cardPadding),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Selected: ${state.items.size} / ${state.maxImagesAllowed}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            LocalAiStatusPill(status = localAiState.toLocalEngineStatus())
                        }
                        Text(
                            text = "Images are analysed sequentially one at a time using local Gemma 4 E2B + offline OCR to protect RAM (max ${state.maxImagesAllowed} images for this device profile).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            PrimaryButton(
                                text = if (state.isPreparingImages) "Loading…" else "Select Images",
                                leadingIcon = Icons.Outlined.PhotoLibrary,
                                enabled = !state.isBatchRunning && !state.isPreparingImages && state.items.size < state.maxImagesAllowed,
                                onClick = launchMultiPicker,
                                modifier = Modifier.weight(1f),
                            )
                            SecondaryButton(
                                text = "Clear",
                                leadingIcon = Icons.Outlined.ClearAll,
                                enabled = !state.isBatchRunning && state.items.isNotEmpty(),
                                onClick = onClearSelection,
                                modifier = Modifier.weight(0.65f),
                            )
                        }

                        // Execution mode selector
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AnalysisExecutionMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = localAiState.analysisMode == mode,
                                    onClick = { if (!state.isBatchRunning) onSelectAnalysisMode(mode) },
                                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                    enabled = !state.isBatchRunning,
                                )
                            }
                        }

                        if (state.isBatchRunning) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Processing image ${state.currentImageIndex ?: 0} of ${state.items.size} (${(state.overallProgress * 100).toInt()}%)…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                LinearProgressIndicator(
                                    progress = { state.overallProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(999.dp)),
                                    strokeCap = StrokeCap.Round,
                                )
                                SecondaryButton(
                                    text = "Cancel Batch",
                                    leadingIcon = Icons.Outlined.Stop,
                                    onClick = onCancelBatchClick,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            when {
                                !localAiState.isModelReady && localAiState.modelStatus == ModelStatus.INSTALLED -> {
                                    PrimaryButton(
                                        text = "Load Gemma 4 E2B",
                                        leadingIcon = Icons.Outlined.Memory,
                                        onClick = onLoadModelClick,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                !localAiState.isModelReady -> {
                                    PrimaryButton(
                                        text = "Manage Local AI Model",
                                        leadingIcon = Icons.Outlined.Memory,
                                        onClick = onOpenModelManagement,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                else -> {
                                    PrimaryButton(
                                        text = "Start Batch Analysis",
                                        leadingIcon = Icons.Outlined.PlayArrow,
                                        enabled = state.items.isNotEmpty() && !state.isPreparingImages,
                                        onClick = onStartBatchClick,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    if (state.hasResumableWork && state.completedCount > 0) {
                                        SecondaryButton(
                                            text = "Resume Pending (${state.pendingCount + state.failedCount})",
                                            leadingIcon = Icons.Outlined.Refresh,
                                            onClick = onResumeBatchClick,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }

                        if (state.activeReport != null || state.completedCount > 0) {
                            SecondaryButton(
                                text = "Compare Images / Open Combined Report",
                                leadingIcon = Icons.Outlined.Compare,
                                onClick = onCompareImagesClick,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            if (state.items.isNotEmpty()) {
                item(key = "queue_stats") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        InfoTag(label = "Pending: ${state.pendingCount}", accentColor = StatusPending)
                        InfoTag(label = "Completed: ${state.completedCount}", accentColor = StatusReady)
                        InfoTag(label = "Failed: ${state.failedCount}", accentColor = StatusError)
                    }
                }

                item(key = "grid_title") {
                    Text(
                        text = "Selected Image Queue",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                items(items = chunkedItems, key = { pair -> pair.joinToString("-") { it.itemId } }) { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        pair.forEach { item ->
                            BatchThumbnailCard(
                                item = item,
                                bitmap = state.thumbnails[item.previewFilePath],
                                isBatchRunning = state.isBatchRunning,
                                onRequestThumbnail = { onRequestThumbnail(item.previewFilePath) },
                                onReplaceClick = { launchReplacePicker(item.itemId) },
                                onRemoveClick = { onRemoveImage(item.itemId) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                item(key = "multi_empty") {
                    EmptyStateView(
                        icon = Icons.Outlined.PhotoLibrary,
                        title = "No images selected",
                        description = "Select multiple images to analyse each one sequentially and compare subjects, characters, dialogues, colours, and scenes offline.",
                        actionLabel = "Select Images",
                        onActionClick = launchMultiPicker,
                    )
                }
            }
        }
    }
}

@Composable
private fun BatchThumbnailCard(
    item: BatchImageItem,
    bitmap: android.graphics.Bitmap?,
    isBatchRunning: Boolean,
    onRequestThumbnail: () -> Unit,
    onReplaceClick: () -> Unit,
    onRemoveClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(item.previewFilePath) {
        if (item.previewFilePath != null && bitmap == null) {
            onRequestThumbnail()
        }
    }
    val statusColor = when (item.status) {
        BatchItemStatus.COMPLETED -> StatusReady
        BatchItemStatus.PROCESSING, BatchItemStatus.PREPARING -> PurplePrimary
        BatchItemStatus.FAILED -> StatusError
        BatchItemStatus.CANCELLED -> StatusPending
        BatchItemStatus.PENDING -> BlueSecondary
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
    ) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Image ${item.index}: ${item.fileName}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = "#${item.index} · ${item.fileName}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            InfoTag(label = item.status.label, accentColor = statusColor)
            if (!item.errorMessage.isNullOrBlank()) {
                Text(
                    text = item.errorMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusError,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!isBatchRunning) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(onClick = onReplaceClick, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.SwapHoriz,
                            contentDescription = "Replace image ${item.index}",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onRemoveClick, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Remove image ${item.index}",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
