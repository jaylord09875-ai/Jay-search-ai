package com.searchai.app.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.ai.model.ModelStatus
import com.searchai.app.ai.model.OfficialGemmaModelSpec
import com.searchai.app.data.image.ImageMetadataReader
import com.searchai.app.ui.components.ConfirmationDialog
import com.searchai.app.ui.components.DetailInfoRow
import com.searchai.app.ui.components.ErrorBanner
import com.searchai.app.ui.components.InfoTag
import com.searchai.app.ui.components.PrimaryButton
import com.searchai.app.ui.components.SearchAIAppBar
import com.searchai.app.ui.components.SecondaryButton
import com.searchai.app.ui.theme.BlueSecondary
import com.searchai.app.ui.theme.PurplePrimary
import com.searchai.app.ui.theme.SearchAiThemeTokens
import com.searchai.app.ui.theme.StatusError
import com.searchai.app.ui.theme.StatusPending
import com.searchai.app.ui.theme.StatusReady

@Composable
fun ModelManagementScreen(
    localAiState: LocalAiUiState,
    onBackClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onRequestDownload: () -> Unit,
    onPauseDownload: () -> Unit,
    onVerifyModel: () -> Unit,
    onLoadModel: () -> Unit,
    onUnloadModel: () -> Unit,
    onRequestDelete: () -> Unit,
    onSelectBackend: (ExecutionBackend) -> Unit,
    onRunTextTest: () -> Unit,
    onCancelInference: () -> Unit,
    onConfirmDownload: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissDialog: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = SearchAiThemeTokens.spacing
    val compat = localAiState.compatibility
    val progress = localAiState.downloadProgress
    val statusColor = when (localAiState.modelStatus) {
        ModelStatus.READY, ModelStatus.INSTALLED -> StatusReady
        ModelStatus.DOWNLOADING, ModelStatus.VERIFYING, ModelStatus.LOADING, ModelStatus.RUNNING ->
            StatusPending
        ModelStatus.ERROR -> StatusError
        ModelStatus.NOT_INSTALLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Column(modifier = modifier.fillMaxSize()) {
        SearchAIAppBar(
            title = "Local AI Model",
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
            if (localAiState.errorMessage != null) {
                item(key = "error") {
                    ErrorBanner(message = localAiState.errorMessage)
                }
            }

            // Status summary card
            item(key = "model_overview") {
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
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = localAiState.modelName,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            InfoTag(
                                label = localAiState.modelStatus.label,
                                accentColor = statusColor,
                            )
                        }
                        DetailInfoRow("Runtime", localAiState.runtimeName)
                        DetailInfoRow("Artifact", localAiState.artifactFileName)
                        DetailInfoRow(
                            "Expected Size",
                            ImageMetadataReader.formatFileSize(OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES) ?: "2.48 GB",
                        )
                        DetailInfoRow(
                            "Active Backend",
                            localAiState.activeBackend?.name ?: "Not loaded",
                        )
                        DetailInfoRow(
                            "Vision Support",
                            when (localAiState.capabilities?.supportsVision) {
                                true -> "Verified in model bundle"
                                false -> "Not reported by model"
                                null -> "Pending model verification"
                            },
                        )
                    }
                }
            }

            // Download / verify / load controls
            item(key = "download_controls") {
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
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Text(
                            text = "Model Lifecycle",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        if (localAiState.modelStatus == ModelStatus.DOWNLOADING ||
                            localAiState.modelStatus == ModelStatus.VERIFYING ||
                            progress.downloadedBytes > 0L
                        ) {
                            val downloadedStr = ImageMetadataReader.formatFileSize(progress.downloadedBytes) ?: "0 B"
                            val totalStr = ImageMetadataReader.formatFileSize(progress.totalBytes) ?: "2.31 GB"
                            Text(
                                text = when {
                                    localAiState.modelStatus == ModelStatus.VERIFYING -> "Verifying SHA-256 checksum…"
                                    progress.isPaused -> "Paused at ${progress.percentage}% ($downloadedStr / $totalStr)"
                                    else -> "${progress.percentage}% ($downloadedStr / $totalStr)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LinearProgressIndicator(
                                progress = { progress.fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = PurplePrimary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                strokeCap = StrokeCap.Round,
                            )
                        }

                        when {
                            localAiState.isDownloading -> {
                                SecondaryButton(
                                    text = "Pause Download",
                                    leadingIcon = Icons.Outlined.Pause,
                                    onClick = onPauseDownload,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            !localAiState.isInstalledOrLoaded -> {
                                PrimaryButton(
                                    text = if (progress.downloadedBytes > 0L) "Resume Download" else "Download Model",
                                    leadingIcon = Icons.Outlined.Download,
                                    onClick = onRequestDownload,
                                    enabled = compat?.hasRequiredAbi != false,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            localAiState.modelStatus == ModelStatus.INSTALLED -> {
                                PrimaryButton(
                                    text = "Load Gemma 4 E2B",
                                    leadingIcon = Icons.Outlined.PlayArrow,
                                    onClick = onLoadModel,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            localAiState.modelStatus == ModelStatus.READY -> {
                                SecondaryButton(
                                    text = "Unload Model",
                                    leadingIcon = Icons.Outlined.Stop,
                                    onClick = onUnloadModel,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            SecondaryButton(
                                text = "Verify",
                                leadingIcon = Icons.Outlined.VerifiedUser,
                                enabled = localAiState.isInstalledOrLoaded && !localAiState.isRunningInference,
                                onClick = onVerifyModel,
                                modifier = Modifier.weight(1f),
                            )
                            SecondaryButton(
                                text = "Delete",
                                leadingIcon = Icons.Outlined.DeleteOutline,
                                enabled = localAiState.isInstalledOrLoaded || progress.downloadedBytes > 0L,
                                onClick = onRequestDelete,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Preferred backend selection
            item(key = "backend_selection") {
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
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Text(
                            text = "Execution Backend",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "CPU is the safest default. GPU falls back to CPU if initialization fails.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            if (localAiState.preferredBackend == ExecutionBackend.CPU) {
                                PrimaryButton(
                                    text = "CPU",
                                    onClick = { onSelectBackend(ExecutionBackend.CPU) },
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                SecondaryButton(
                                    text = "CPU",
                                    onClick = { onSelectBackend(ExecutionBackend.CPU) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (localAiState.preferredBackend == ExecutionBackend.GPU) {
                                PrimaryButton(
                                    text = "GPU",
                                    onClick = { onSelectBackend(ExecutionBackend.GPU) },
                                    enabled = compat?.hasOpenClLibrary != false,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                SecondaryButton(
                                    text = "GPU",
                                    onClick = { onSelectBackend(ExecutionBackend.GPU) },
                                    enabled = compat?.hasOpenClLibrary != false,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            // Device compatibility report
            item(key = "compatibility") {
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
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Device Compatibility",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            InfoTag(
                                label = compat?.recommendedBackend?.name ?: "Checking",
                                accentColor = BlueSecondary,
                            )
                        }
                        DetailInfoRow("Status", compat?.summaryMessage ?: "Checking…")
                        DetailInfoRow(
                            "Total RAM",
                            ImageMetadataReader.formatFileSize(compat?.totalRamBytes) ?: "—",
                        )
                        DetailInfoRow(
                            "Available RAM",
                            ImageMetadataReader.formatFileSize(compat?.availableRamBytes) ?: "—",
                        )
                        DetailInfoRow(
                            "Free Storage",
                            ImageMetadataReader.formatFileSize(compat?.availableStorageBytes) ?: "—",
                        )
                        DetailInfoRow(
                            "CPU ABIs",
                            compat?.supportedAbis?.joinToString(", ").orEmpty().ifBlank { "—" },
                        )
                        compat?.warnings?.forEach { warning ->
                            Text(
                                text = "• $warning",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusPending,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        SecondaryButton(
                            text = "Re-check Device",
                            leadingIcon = Icons.Outlined.Refresh,
                            onClick = onRefreshClick,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Local Text Inference Diagnostic Test
            item(key = "text_test") {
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
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        Text(
                            text = "Text Inference Test",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Verify the loaded LiteRT-LM model responds locally offline before running image analysis.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (localAiState.isRunningInference) {
                            SecondaryButton(
                                text = "Cancel Inference",
                                leadingIcon = Icons.Outlined.Stop,
                                onClick = onCancelInference,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            PrimaryButton(
                                text = "Run Text Test",
                                leadingIcon = Icons.Outlined.Memory,
                                enabled = localAiState.isModelReady,
                                onClick = onRunTextTest,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (localAiState.lastTextTestOutput.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = localAiState.lastTextTestOutput,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            localAiState.lastTextTestDurationMs?.let { ms ->
                                Text(
                                    text = "Completed in ${ms} ms",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusReady,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    when (localAiState.confirmDialog) {
        ModelConfirmDialog.NONE -> Unit
        ModelConfirmDialog.CONFIRM_DOWNLOAD -> {
            ConfirmationDialog(
                title = "Download Gemma 4 E2B?",
                message = "Download ${OfficialGemmaModelSpec.ARTIFACT_FILE_NAME} (~2.31 GiB) from the official Hugging Face litert-community repository into app-specific storage? Once verified, all inference runs offline.",
                confirmText = "Download",
                onConfirm = onConfirmDownload,
                onDismiss = onDismissDialog,
            )
        }
        ModelConfirmDialog.CONFIRM_DELETE -> {
            ConfirmationDialog(
                title = "Delete Model?",
                message = "Unload and delete the downloaded Gemma 4 E2B model file and cache from device storage?",
                confirmText = "Delete",
                isDestructive = true,
                onConfirm = onConfirmDelete,
                onDismiss = onDismissDialog,
            )
        }
    }
}
