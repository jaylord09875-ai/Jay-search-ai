package com.searchai.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.searchai.app.ai.analysis.AnalysisExecutionMode
import com.searchai.app.ai.analysis.AnalysisPassProgress
import com.searchai.app.ai.analysis.PassStatus
import com.searchai.app.ai.model.ModelStatus
import androidx.compose.material3.FilterChip
import com.searchai.app.ui.components.AnalysisProgressIndicator
import com.searchai.app.ui.components.ErrorBanner
import com.searchai.app.ui.components.ImagePreviewCard
import com.searchai.app.ui.components.InfoTag
import com.searchai.app.ui.components.LocalAiStatusPill
import com.searchai.app.ui.components.PrimaryButton
import com.searchai.app.ui.components.SearchAIAppBar
import com.searchai.app.ui.components.SecondaryButton
import com.searchai.app.ui.state.AnalysisStageItem
import com.searchai.app.ui.state.StageStatus
import com.searchai.app.ui.theme.MonospaceValueStyle
import com.searchai.app.ui.theme.SearchAiTheme
import com.searchai.app.ui.theme.SearchAiThemeTokens
import com.searchai.app.ui.theme.StatusPending
import com.searchai.app.ui.theme.StatusReady

@Composable
fun AnalysisProgressScreen(
    uiState: MainUiState,
    onBackClick: () -> Unit,
    onViewReportTemplateClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedImage: ImageUploadUiModel = ImageUploadUiModel(),
    localAiState: LocalAiUiState = LocalAiUiState(),
    onOpenModelManagement: () -> Unit = {},
    onLoadModel: () -> Unit = {},
    onSelectAnalysisMode: (AnalysisExecutionMode) -> Unit = {},
    onRunImageAnalysis: () -> Unit = {},
    onRunLocalOcr: () -> Unit = {},
    onCancelInference: () -> Unit = {},
) {
    val spacing = SearchAiThemeTokens.spacing
    val activeStage = uiState.currentActiveStage
    val hasPreparedImage = selectedImage.hasValidImage && !selectedImage.processingFilePath.isNullOrBlank()
    val hasResponse = localAiState.streamingText.isNotBlank() || localAiState.lastImageResponse != null

    Column(modifier = modifier.fillMaxSize()) {
        SearchAIAppBar(
            title = "Analysing Your Image",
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
            if (selectedImage.hasValidImage && selectedImage.previewBitmap != null) {
                item(key = "selected_image_preview") {
                    ImagePreviewCard(
                        selectedFileName = selectedImage.metadata?.fileName,
                        selectedMetadataLabel = selectedImage.metadata?.let { meta ->
                            listOfNotNull(
                                meta.formatLabel,
                                meta.resolutionLabel,
                                meta.formattedSize,
                                meta.source.label,
                            ).joinToString(" · ")
                        },
                        previewBitmap = selectedImage.previewBitmap,
                        heightDp = 210,
                    )
                }
            }

            if (localAiState.errorMessage != null) {
                item(key = "ai_error") {
                    ErrorBanner(message = localAiState.errorMessage)
                }
            }

            item(key = "local_ai_controls") {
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
                                text = localAiState.modelName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            LocalAiStatusPill(status = localAiState.toLocalEngineStatus())
                        }
                        Text(
                            text = when {
                                localAiState.isRunningInference ->
                                    "Running ${localAiState.analysisMode.label} on ${localAiState.activeBackend?.name ?: "CPU"}…"
                                localAiState.isModelReady && hasPreparedImage ->
                                    "Ready offline. Reuses the same prepared image safely without duplicate decoding."
                                localAiState.isModelReady ->
                                    "Model ready offline. Select a valid image on the Upload screen first."
                                localAiState.modelStatus == ModelStatus.INSTALLED ->
                                    "Model verified on device. Load it to enable local vision inference."
                                localAiState.modelStatus == ModelStatus.LOADING ->
                                    "Loading model weights into memory off the main thread…"
                                else ->
                                    "Download and verify Gemma 4 E2B in Model Management to run full AI analysis. Offline OCR is available immediately below."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        // Sequential Multi-Pass vs Reduced Single-Pass selector (Module 6 & 9)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AnalysisExecutionMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = localAiState.analysisMode == mode,
                                    onClick = { if (!localAiState.isRunningInference) onSelectAnalysisMode(mode) },
                                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) },
                                    enabled = !localAiState.isRunningInference,
                                )
                            }
                        }
                        val compatNote = localAiState.compatibility?.let { compat ->
                            if (compat.supportsMultiPass) {
                                "Device supports sequential 6-pass mode (max ${compat.maxRecommendedImageDimension}px)."
                            } else {
                                "RAM-conservative recommendation: Reduced Single-Pass (max ${compat.maxRecommendedImageDimension}px)."
                            }
                        }
                        if (compatNote != null) {
                            Text(
                                text = compatNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        when {
                            localAiState.isRunningInference -> {
                                SecondaryButton(
                                    text = "Cancel Analysis",
                                    leadingIcon = Icons.Outlined.Stop,
                                    onClick = onCancelInference,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            localAiState.isModelReady -> {
                                PrimaryButton(
                                    text = if (localAiState.analysisMode == AnalysisExecutionMode.FULL_MULTI_PASS) {
                                        "Run 6-Pass Analysis"
                                    } else {
                                        "Run Image Analysis"
                                    },
                                    leadingIcon = Icons.Outlined.PlayArrow,
                                    enabled = hasPreparedImage,
                                    onClick = onRunImageAnalysis,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            localAiState.modelStatus == ModelStatus.INSTALLED -> {
                                PrimaryButton(
                                    text = "Load Gemma 4 E2B",
                                    leadingIcon = Icons.Outlined.Memory,
                                    onClick = onLoadModel,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            else -> {
                                PrimaryButton(
                                    text = "Manage Local AI Model",
                                    leadingIcon = Icons.Outlined.Memory,
                                    onClick = onOpenModelManagement,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        SecondaryButton(
                            text = if (localAiState.isRunningOcr) "Running Offline OCR…" else "Run Offline OCR",
                            enabled = !localAiState.isRunningOcr && hasPreparedImage,
                            onClick = onRunLocalOcr,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (localAiState.analysisMode == AnalysisExecutionMode.FULL_MULTI_PASS) {
                item(key = "multipass_header") {
                    Text(
                        text = "Sequential Multi-Pass Progress",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }
                items(items = localAiState.passProgress, key = { "pass_${it.passNumber}" }) { pass ->
                    PassProgressRowCard(pass = pass)
                }
            }

            if (hasResponse) {
                item(key = "live_response") {
                    val parsed = localAiState.lastImageResponse
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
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
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Model Response",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (parsed != null) {
                                    InfoTag(
                                        label = "${parsed.backendUsed.name} · ${parsed.inferenceDurationMs} ms",
                                        accentColor = StatusReady,
                                    )
                                }
                            }
                            if (parsed?.parseError != null) {
                                Text(
                                    text = parsed.parseError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = localAiState.streamingText.ifBlank { parsed?.rawText.orEmpty() },
                                style = MonospaceValueStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            item(key = "progress_header") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(spacing.lg),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val statusLabel = when {
                            localAiState.isRunningInference -> "Running"
                            localAiState.lastImageResponse != null -> "Complete"
                            activeStage != null -> "In Progress"
                            else -> "Idle"
                        }
                        val progressValue = when {
                            localAiState.lastImageResponse != null -> 1f
                            localAiState.isRunningInference -> 0.5f
                            else -> uiState.analysisProgress
                        }
                        AnalysisProgressIndicator(
                            progress = progressValue,
                            statusLabel = statusLabel,
                        )
                    }
                }
            }

            item(key = "stages_title") {
                Text(
                    text = "Analysis Pipeline Stages",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            items(items = uiState.analysisStages, key = { it.index }) { stage ->
                StageRowCard(stage = stage)
            }

            item(key = "preview_results_action") {
                SecondaryButton(
                    text = if (hasResponse) "View Analysis Report" else "Inspect Report Layout",
                    leadingIcon = Icons.Outlined.Assessment,
                    onClick = onViewReportTemplateClick,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun StageRowCard(
    stage: AnalysisStageItem,
    modifier: Modifier = Modifier,
) {
    val (icon, tint, label) = when (stage.status) {
        StageStatus.COMPLETED -> Triple(
            Icons.Rounded.CheckCircle,
            StatusReady,
            "Completed",
        )
        StageStatus.ACTIVE -> Triple(
            Icons.Rounded.RadioButtonChecked,
            MaterialTheme.colorScheme.primary,
            "Active",
        )
        StageStatus.PENDING -> Triple(
            Icons.Rounded.HourglassEmpty,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Pending",
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (stage.status == StageStatus.ACTIVE) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = "$label: ${stage.title}",
                    tint = tint,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${stage.index}. ${stage.title}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stage.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
            )
        }
    }
}

@Composable
private fun PassProgressRowCard(
    pass: AnalysisPassProgress,
    modifier: Modifier = Modifier,
) {
    val (icon, tint, label) = when (pass.status) {
        PassStatus.COMPLETED -> Triple(Icons.Rounded.CheckCircle, StatusReady, "Completed")
        PassStatus.ACTIVE -> Triple(Icons.Rounded.RadioButtonChecked, MaterialTheme.colorScheme.primary, "Running")
        PassStatus.SKIPPED -> Triple(Icons.Rounded.HourglassEmpty, MaterialTheme.colorScheme.secondary, "Skipped")
        PassStatus.FAILED -> Triple(Icons.Rounded.HourglassEmpty, StatusPending, "Warning")
        PassStatus.PENDING -> Triple(Icons.Rounded.HourglassEmpty, MaterialTheme.colorScheme.onSurfaceVariant, "Pending")
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (pass.status == PassStatus.ACTIVE) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = "$label: Pass ${pass.passNumber}",
                    tint = tint,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Pass ${pass.passNumber}: ${pass.title}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (pass.detail.isNotBlank()) {
                    Text(
                        text = pass.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0E0F14)
@Composable
private fun AnalysisProgressScreenPreview() {
    SearchAiTheme(darkTheme = true) {
        AnalysisProgressScreen(
            uiState = MainUiState(),
            onBackClick = {},
            onViewReportTemplateClick = {},
        )
    }
}
