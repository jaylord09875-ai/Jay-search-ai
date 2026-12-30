package com.searchai.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.searchai.app.ai.analysis.DialogueEntry
import com.searchai.app.ai.analysis.OcrAnalysisOutput
import com.searchai.app.ai.analysis.ParsedAiResponse
import com.searchai.app.data.image.ImageMetadataReader
import com.searchai.app.domain.model.SavedHistoryReport
import com.searchai.app.ui.components.AnalysisSectionCard
import com.searchai.app.ui.components.CharacterAnalysisCard
import com.searchai.app.ui.components.ColourPaletteCard
import com.searchai.app.ui.components.DetailInfoRow
import com.searchai.app.ui.components.DialogueCard
import com.searchai.app.ui.components.EditDialogueDialog
import com.searchai.app.ui.components.EmotionEstimateCard
import com.searchai.app.ui.components.ErrorBanner
import com.searchai.app.ui.components.ImagePreviewCard
import com.searchai.app.ui.components.InfoTag
import com.searchai.app.ui.components.PrimaryButton
import com.searchai.app.ui.components.SearchAIAppBar
import com.searchai.app.ui.components.SecondaryButton
import com.searchai.app.ui.navigation.SearchAiRoute
import com.searchai.app.ui.state.ReportSectionKey
import com.searchai.app.ui.state.SearchAiCatalog
import com.searchai.app.ui.theme.CategoryArtStyleTint
import com.searchai.app.ui.theme.CategoryCharacterTint
import com.searchai.app.ui.theme.CategoryColourTint
import com.searchai.app.ui.theme.CategoryLightingTint
import com.searchai.app.ui.theme.CategoryQualityTint
import com.searchai.app.ui.theme.CategorySceneTint
import com.searchai.app.ui.theme.CategoryTextTint
import com.searchai.app.ui.theme.PurplePrimary
import com.searchai.app.ui.theme.SearchAiTheme
import com.searchai.app.ui.theme.SearchAiThemeTokens
import com.searchai.app.ui.theme.StatusPending
import com.searchai.app.utils.AnalysisFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalysisResultsScreen(
    uiState: MainUiState,
    onBackClick: () -> Unit,
    onToggleSection: (ReportSectionKey) -> Unit,
    onExpandAll: () -> Unit,
    onCollapseAll: () -> Unit,
    onShareClick: () -> Unit,
    onExportClick: () -> Unit,
    onNavigateToRoute: (String) -> Unit,
    modifier: Modifier = Modifier,
    selectedImage: ImageUploadUiModel = ImageUploadUiModel(),
    savedReport: SavedHistoryReport? = null,
    savedReportBitmap: Bitmap? = null,
    realResponse: ParsedAiResponse? = null,
    ocrOutput: OcrAnalysisOutput? = null,
    isRunningOcr: Boolean = false,
    ocrErrorMessage: String? = null,
    editedDialogues: Map<String, String> = emptyMap(),
    editingDialogue: DialogueEntry? = null,
    onSaveReportClick: () -> Unit = {},
    onExportTxtClick: () -> Unit = onExportClick,
    onExportJsonClick: () -> Unit = onExportClick,
    onToggleFavouriteClick: () -> Unit = {},
    onRenameReportClick: () -> Unit = {},
    onRunLocalOcr: () -> Unit = {},
    onRunCharacterAnalysis: () -> Unit = {},
    onRunEmotionAnalysis: () -> Unit = {},
    onRunDialogueExtraction: () -> Unit = {},
    isModelReady: Boolean = false,
    isRunningInference: Boolean = false,
    onEditDialogueClick: (DialogueEntry) -> Unit = {},
    onSaveDialogueEdit: (String, String) -> Unit = { _, _ -> },
    onCancelDialogueEdit: () -> Unit = {},
    onRevertDialogueEdit: (String) -> Unit = {},
    onNotifyCopied: (String) -> Unit = {},
) {
    val spacing = SearchAiThemeTokens.spacing
    val context = LocalContext.current
    val expanded = uiState.expandedReportSections
    val structured = realResponse?.structured
    val characters = structured?.characters.orEmpty()
    val dialogues = structured?.dialogues.orEmpty()
    val hasAnyAnalysis = realResponse != null || (ocrOutput != null && ocrOutput.rawText.isNotBlank())
    val canSaveReport = (realResponse != null && structured?.status?.equals("error", ignoreCase = true) != true) ||
        (ocrOutput != null && ocrOutput.rawText.isNotBlank())
    var showExportMenu by remember { mutableStateOf(false) }

    val displayFileName = savedReport?.imageName
        ?: selectedImage.metadata?.fileName
        ?: uiState.uploadState.selectedFileName
    val displayTitle = savedReport?.title
        ?: selectedImage.metadata?.fileName
        ?: uiState.uploadState.selectedFileName
        ?: "Untitled Image"
    val displayResolution = when {
        savedReport?.imageWidth != null && savedReport.imageHeight != null ->
            "${savedReport.imageWidth} × ${savedReport.imageHeight} px"
        else -> selectedImage.metadata?.resolutionLabel
    }
    val displayFormattedSize = if (savedReport != null) {
        ImageMetadataReader.formatFileSize(savedReport.imageSize)
    } else {
        selectedImage.metadata?.formattedSize
    }
    val displayOrientation = if (savedReport != null) {
        savedReport.payload.orientationDegrees
    } else {
        selectedImage.metadata?.orientationDegrees
    }
    val displayMetadataLabel = when {
        savedReport != null -> listOfNotNull(
            savedReport.payload.formatLabel,
            displayResolution,
            displayFormattedSize,
        ).joinToString(" · ").ifBlank { "Saved offline report" }
        selectedImage.metadata != null -> listOfNotNull(
            selectedImage.metadata.formatLabel,
            selectedImage.metadata.resolutionLabel,
            selectedImage.metadata.formattedSize,
        ).joinToString(" · ")
        else -> "Report ready — zero fabricated results"
    }
    val displayBitmap = if (savedReport != null) savedReportBitmap else selectedImage.previewBitmap

    val copyToClipboard: (label: String, text: String, confirmation: String) -> Unit = { label, text, confirmation ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard != null && text.isNotBlank()) {
            clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
            onNotifyCopied(confirmation)
        } else {
            onNotifyCopied("Nothing available to copy yet.")
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SearchAIAppBar(
            title = if (savedReport != null) "Saved Report" else "Analysis Report",
            onBackClick = onBackClick,
            actions = {
                if (savedReport != null) {
                    IconButton(onClick = onToggleFavouriteClick) {
                        Icon(
                            imageVector = if (savedReport.isFavourite) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                            contentDescription = if (savedReport.isFavourite) "Remove from favourites" else "Add to favourites",
                            tint = if (savedReport.isFavourite) StatusPending else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = {
                        val full = AnalysisFormatter.formatAllAnalysis(realResponse, ocrOutput, editedDialogues)
                        copyToClipboard("Search AI Analysis", full, "All analysis copied.")
                    },
                    enabled = hasAnyAnalysis,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy all analysis",
                    )
                }
                IconButton(
                    onClick = onShareClick,
                    enabled = hasAnyAnalysis,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = "Share report",
                    )
                }
                Box {
                    IconButton(
                        onClick = { showExportMenu = true },
                        enabled = hasAnyAnalysis,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FileDownload,
                            contentDescription = "Export report",
                        )
                    }
                    DropdownMenu(
                        expanded = showExportMenu,
                        onDismissRequest = { showExportMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Export as TXT") },
                            onClick = {
                                showExportMenu = false
                                onExportTxtClick()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Export as JSON") },
                            onClick = {
                                showExportMenu = false
                                onExportJsonClick()
                            },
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
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            // Top Preview & Metadata
            item(key = "top_preview") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    ImagePreviewCard(
                        emptyMessage = "No analysed image loaded",
                        selectedFileName = displayFileName,
                        selectedMetadataLabel = displayMetadataLabel,
                        previewBitmap = displayBitmap,
                        heightDp = 190,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = displayTitle,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (savedReport != null) {
                                    IconButton(onClick = onRenameReportClick) {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = "Rename report",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = when {
                                    savedReport != null && realResponse != null ->
                                        "Saved offline · ${realResponse.backendUsed.name} (${realResponse.inferenceDurationMs} ms)"
                                    savedReport != null ->
                                        "Saved offline report"
                                    realResponse != null ->
                                        "Local ${realResponse.backendUsed.name} (${realResponse.inferenceDurationMs} ms)"
                                    ocrOutput != null ->
                                        "Offline OCR completed (${ocrOutput.durationMs} ms)"
                                    else -> "Awaiting local AI or OCR analysis"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row {
                            TextButton(onClick = onExpandAll) {
                                Text("Expand", style = MaterialTheme.typography.labelMedium)
                            }
                            TextButton(onClick = onCollapseAll) {
                                Text("Collapse", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        PrimaryButton(
                            text = if (savedReport != null) "Update / Save As" else "Save Analysis",
                            leadingIcon = Icons.Outlined.Save,
                            enabled = canSaveReport,
                            onClick = onSaveReportClick,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Copy All",
                            leadingIcon = Icons.Outlined.ContentCopy,
                            enabled = hasAnyAnalysis,
                            onClick = {
                                val full = AnalysisFormatter.formatAllAnalysis(realResponse, ocrOutput, editedDialogues)
                                copyToClipboard("Search AI Analysis", full, "All analysis copied.")
                            },
                            modifier = Modifier.weight(0.85f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        SecondaryButton(
                            text = "Export TXT",
                            leadingIcon = Icons.Outlined.FileDownload,
                            enabled = hasAnyAnalysis,
                            onClick = onExportTxtClick,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Export JSON",
                            leadingIcon = Icons.Outlined.FileDownload,
                            enabled = hasAnyAnalysis,
                            onClick = onExportJsonClick,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Share",
                            leadingIcon = Icons.Outlined.Share,
                            enabled = hasAnyAnalysis,
                            onClick = onShareClick,
                            modifier = Modifier.weight(0.85f),
                        )
                    }
                }
            }

            // Overview 2x2 Grid
            item(key = "overview") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    Text(
                        text = "Overview",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = spacing.xs),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        OverviewStatCard(
                            label = "Objects Detected",
                            value = structured?.objects?.size?.toString() ?: "—",
                            modifier = Modifier.weight(1f),
                        )
                        OverviewStatCard(
                            label = "Characters",
                            value = structured?.let { maxOf(it.characterCount, it.characters.size).toString() } ?: "—",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        OverviewStatCard(
                            label = "Dialogues / OCR",
                            value = when {
                                structured != null -> structured.dialogues.size.toString()
                                ocrOutput != null -> ocrOutput.blocks.size.toString()
                                else -> "—"
                            },
                            modifier = Modifier.weight(1f),
                        )
                        OverviewStatCard(
                            label = "Image Style",
                            value = structured?.artStyle?.ifBlank { "—" } ?: "—",
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            item(key = "sections_heading") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(
                        text = "Detailed Sections",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(top = spacing.sm),
                    )
                    // Provenance & qualitative confidence legend (Module 7 & 11)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        InfoTag(label = "Directly Visible", accentColor = CategorySceneTint)
                        InfoTag(label = "OCR Original", accentColor = CategoryTextTint)
                        InfoTag(label = "AI Estimate", accentColor = PurplePrimary)
                        InfoTag(label = "Uncertain / Unknown", accentColor = StatusPending)
                    }
                    val vr = realResponse?.validationReport ?: structured?.validationReport
                    if (vr != null && vr.hasIssues) {
                        ErrorBanner(
                            message = buildString {
                                append("Validation notes: ")
                                append(vr.warnings.joinToString(" · ").ifBlank { "Consistency checks adjusted output safely." })
                            },
                        )
                    }
                }
            }

            // 1. Image Overview
            item(key = ReportSectionKey.IMAGE_OVERVIEW.name) {
                AnalysisSectionCard(
                    title = "1. Image Overview",
                    subtitle = ReportSectionKey.IMAGE_OVERVIEW.subtitle,
                    icon = Icons.Outlined.Description,
                    accentColor = PurplePrimary,
                    expanded = ReportSectionKey.IMAGE_OVERVIEW in expanded,
                    onToggleExpand = { onToggleSection(ReportSectionKey.IMAGE_OVERVIEW) },
                ) {
                    if (realResponse?.parseError != null) {
                        ErrorBanner(message = realResponse.parseError)
                        Spacer(modifier = Modifier.height(spacing.xs))
                    }
                    DetailInfoRow(
                        "Description",
                        structured?.imageDescription?.ifBlank { realResponse.rawText }
                            ?: realResponse?.rawText
                            ?: "Not analysed yet",
                    )
                    DetailInfoRow("Main Subject", structured?.mainSubject?.ifBlank { "—" } ?: "—")
                    if (!structured?.secondarySubjects.isNullOrEmpty()) {
                        DetailInfoRow("Secondary Subjects", structured.secondarySubjects.joinToString(", "))
                    }
                    DetailInfoRow("Art Style", structured?.artStyle?.ifBlank { "—" } ?: "—")
                    DetailInfoRow("Camera Perspective", structured?.cameraPerspective?.ifBlank { "—" } ?: "—")
                    DetailInfoRow("Composition", structured?.composition?.ifBlank { "—" } ?: "—")
                    if (realResponse != null) {
                        DetailInfoRow("Execution Mode", realResponse.executionMode.label)
                    }
                    if (!structured?.uncertainties.isNullOrEmpty()) {
                        DetailInfoRow("Uncertainties", structured.uncertainties.joinToString("; "))
                    }
                    Spacer(modifier = Modifier.height(spacing.xs))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        SearchAiCatalog.artStyleOptions.forEach { style ->
                            InfoTag(label = style, accentColor = CategoryArtStyleTint)
                        }
                    }
                }
            }

            // 2. Objects & Scene
            item(key = ReportSectionKey.OBJECTS_AND_SCENE.name) {
                AnalysisSectionCard(
                    title = "2. Objects & Scene",
                    subtitle = ReportSectionKey.OBJECTS_AND_SCENE.subtitle,
                    icon = Icons.Outlined.Landscape,
                    accentColor = CategorySceneTint,
                    expanded = ReportSectionKey.OBJECTS_AND_SCENE in expanded,
                    onToggleExpand = { onToggleSection(ReportSectionKey.OBJECTS_AND_SCENE) },
                ) {
                    DetailInfoRow(
                        "Visible Objects",
                        structured?.objects?.joinToString(", ")?.ifBlank { "—" } ?: "—",
                    )
                    DetailInfoRow(
                        "Foreground Objects",
                        structured?.foregroundObjects?.joinToString(", ")?.ifBlank { "—" } ?: "—",
                    )
                    DetailInfoRow(
                        "Background Objects",
                        structured?.backgroundObjects?.joinToString(", ")?.ifBlank { "—" } ?: "—",
                    )
                    if (!structured?.actionsAndGestures.isNullOrEmpty()) {
                        DetailInfoRow(
                            "Actions & Gestures",
                            structured.actionsAndGestures.joinToString(", "),
                        )
                    }
                    DetailInfoRow("Environment", structured?.scene?.environment?.ifBlank { "—" } ?: "—")
                    DetailInfoRow("Foreground", structured?.scene?.foreground?.ifBlank { "—" } ?: "—")
                    DetailInfoRow("Background", structured?.scene?.background?.ifBlank { "—" } ?: "—")
                    Spacer(modifier = Modifier.height(spacing.xs))
                    SecondaryButton(
                        text = "Open Object Details",
                        onClick = { onNavigateToRoute(SearchAiRoute.OBJECT_DETAILS) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 3. Character Analysis (separate card per distinguishable character + linked dialogues)
            item(key = ReportSectionKey.CHARACTER_ANALYSIS.name) {
                AnalysisSectionCard(
                    title = "3. Character Analysis",
                    subtitle = if (characters.isNotEmpty()) "${characters.size} character(s) found" else ReportSectionKey.CHARACTER_ANALYSIS.subtitle,
                    icon = Icons.Outlined.PersonOutline,
                    accentColor = CategoryCharacterTint,
                    expanded = ReportSectionKey.CHARACTER_ANALYSIS in expanded,
                    onToggleExpand = { onToggleSection(ReportSectionKey.CHARACTER_ANALYSIS) },
                ) {
                    if (characters.isEmpty()) {
                        Text(
                            text = "No distinguishable characters extracted yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            characters.forEach { character ->
                                val linkedDialogues = dialogues.filter { it.characterId == character.characterId }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    CharacterAnalysisCard(
                                        character = character,
                                        onCopyNameClick = {
                                            copyToClipboard(
                                                "Character Name",
                                                character.name,
                                                "Character name copied.",
                                            )
                                        },
                                        onCopyDetailsClick = {
                                            copyToClipboard(
                                                "Character Details",
                                                AnalysisFormatter.formatCharacterDetails(character),
                                                "Character details copied.",
                                            )
                                        },
                                    )
                                    if (linkedDialogues.isNotEmpty()) {
                                        Text(
                                            text = "Linked dialogue(s) for ${character.name}:",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = CategoryTextTint,
                                            modifier = Modifier.padding(start = 4.dp),
                                        )
                                        linkedDialogues.forEach { entry ->
                                            val eff = AnalysisFormatter.effectiveDialogueText(entry, editedDialogues)
                                            Text(
                                                text = "• [${entry.dialogueId}] \"$eff\"${if (entry.isUncertain) " (uncertain)" else ""}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(start = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Text(
                        text = "Search AI does not identify real people or infer exact ages/identities.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        SecondaryButton(
                            text = "Analyse Characters",
                            enabled = isModelReady && !isRunningInference && selectedImage.hasValidImage,
                            onClick = onRunCharacterAnalysis,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Details",
                            onClick = { onNavigateToRoute(SearchAiRoute.CHARACTER_DETAILS) },
                            modifier = Modifier.weight(0.7f),
                        )
                    }
                }
            }

            // 4. Character Emotions
            item(key = ReportSectionKey.CHARACTER_EMOTIONS.name) {
                AnalysisSectionCard(
                    title = "4. Character Emotions",
                    subtitle = ReportSectionKey.CHARACTER_EMOTIONS.subtitle,
                    icon = Icons.Outlined.Mood,
                    accentColor = CategoryLightingTint,
                    expanded = ReportSectionKey.CHARACTER_EMOTIONS in expanded,
                    onToggleExpand = { onToggleSection(ReportSectionKey.CHARACTER_EMOTIONS) },
                ) {
                    if (characters.isEmpty()) {
                        Text(
                            text = "No expression estimates available yet. Unclear or obscured faces default to \"Unclear\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            characters.forEach { character ->
                                EmotionEstimateCard(character = character)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.xs))
                    SecondaryButton(
                        text = "Estimate Expressions",
                        enabled = isModelReady && !isRunningInference && selectedImage.hasValidImage,
                        onClick = onRunEmotionAnalysis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 5. Dialogue Extraction (individual Copy + Edit + Revert + Copy All Dialogues)
            item(key = ReportSectionKey.DIALOGUE_EXTRACTION.name) {
                AnalysisSectionCard(
                    title = "5. Dialogue Extraction",
                    subtitle = if (dialogues.isNotEmpty()) "${dialogues.size} visible line(s)" else ReportSectionKey.DIALOGUE_EXTRACTION.subtitle,
                    icon = Icons.Outlined.Forum,
                    accentColor = CategoryTextTint,
                    expanded = ReportSectionKey.DIALOGUE_EXTRACTION in expanded,
                    onToggleExpand = { onToggleSection(ReportSectionKey.DIALOGUE_EXTRACTION) },
                ) {
                    if (dialogues.isEmpty()) {
                        Text(
                            text = "No visible dialogue extracted yet. A still image only supports text visibly shown in speech bubbles, captions, subtitles, or dialogue boxes.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        SecondaryButton(
                            text = "Copy All Dialogues",
                            leadingIcon = Icons.Outlined.ContentCopy,
                            onClick = {
                                val allText = AnalysisFormatter.formatAllDialogues(dialogues, editedDialogues)
                                copyToClipboard("All Dialogues", allText, "All dialogues copied.")
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(spacing.sm))
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            dialogues.forEach { entry ->
                                val isEdited = editedDialogues.containsKey(entry.dialogueId)
                                val effective = AnalysisFormatter.effectiveDialogueText(entry, editedDialogues)
                                DialogueCard(
                                    entry = entry,
                                    effectiveText = effective,
                                    isEdited = isEdited,
                                    onCopyClick = {
                                        copyToClipboard(
                                            "Dialogue ${entry.dialogueId}",
                                            AnalysisFormatter.formatSingleDialogue(entry, editedDialogues),
                                            "Dialogue copied.",
                                        )
                                    },
                                    onEditClick = { onEditDialogueClick(entry) },
                                    onRevertClick = { onRevertDialogueEdit(entry.dialogueId) },
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.xs))
                    SecondaryButton(
                        text = "Extract Visible Dialogue",
                        enabled = isModelReady && !isRunningInference && selectedImage.hasValidImage,
                        onClick = onRunDialogueExtraction,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 6. OCR Results (strictly separate offline ML Kit engine)
            item(key = ReportSectionKey.OCR_RESULTS.name) {
                AnalysisSectionCard(
                    title = "6. OCR Results",
                    subtitle = ocrOutput?.engineName ?: "Bundled offline ML Kit OCR (Latin + Devanagari)",
                    icon = Icons.Outlined.TextFields,
                    accentColor = CategoryTextTint,
                    expanded = ReportSectionKey.OCR_RESULTS in expanded,
                    onToggleExpand = { onToggleSection(ReportSectionKey.OCR_RESULTS) },
                ) {
                    if (ocrErrorMessage != null) {
                        ErrorBanner(message = ocrErrorMessage)
                        Spacer(modifier = Modifier.height(spacing.xs))
                    }
                    if (ocrOutput != null && ocrOutput.rawText.isNotBlank()) {
                        if (ocrOutput.detectedLanguages.isNotEmpty()) {
                            DetailInfoRow("Languages", ocrOutput.detectedLanguages.joinToString(", "))
                        }
                        DetailInfoRow("Supported Scripts", ocrOutput.supportedScripts.joinToString(", "))
                        DetailInfoRow("Engine", ocrOutput.engineName)
                        if (ocrOutput.duplicatesRemoved > 0) {
                            DetailInfoRow("Duplicates Removed", ocrOutput.duplicatesRemoved.toString())
                        }
                        val uncertainCount = ocrOutput.blocks.count { it.isUncertain }
                        if (uncertainCount > 0) {
                            Spacer(modifier = Modifier.height(spacing.xs))
                            ErrorBanner(
                                message = "$uncertainCount OCR block(s) flagged as potentially noisy or uncertain. Original extracted text is preserved verbatim below.",
                            )
                        }
                        Spacer(modifier = Modifier.height(spacing.xs))
                        SelectionContainer {
                            Text(
                                text = ocrOutput.rawText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    } else if (ocrOutput != null) {
                        Text(
                            text = "Offline OCR completed — no readable text detected in this image.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = "Run offline on-device OCR to extract exact spelling and punctuation separately from AI descriptions.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(modifier = Modifier.height(spacing.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        PrimaryButton(
                            text = if (isRunningOcr) "Scanning…" else "Run Local OCR",
                            leadingIcon = Icons.Outlined.DocumentScanner,
                            enabled = !isRunningOcr && selectedImage.hasValidImage,
                            onClick = onRunLocalOcr,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Copy",
                            leadingIcon = Icons.Outlined.ContentCopy,
                            enabled = ocrOutput?.rawText?.isNotBlank() == true,
                            onClick = {
                                copyToClipboard(
                                    "OCR Text",
                                    ocrOutput?.rawText.orEmpty(),
                                    "OCR text copied.",
                                )
                            },
                            modifier = Modifier.weight(0.75f),
                        )
                    }
                }
            }

            // 7. Colours & Lighting
            item(key = ReportSectionKey.COLOURS_AND_LIGHTING.name) {
                AnalysisSectionCard(
                    title = "7. Colours & Lighting",
                    subtitle = ReportSectionKey.COLOURS_AND_LIGHTING.subtitle,
                    icon = Icons.Outlined.ColorLens,
                    accentColor = CategoryColourTint,
                    expanded = ReportSectionKey.COLOURS_AND_LIGHTING in expanded,
                    onToggleExpand = { onToggleSection(ReportSectionKey.COLOURS_AND_LIGHTING) },
                ) {
                    if (!structured?.colours.isNullOrEmpty()) {
                        DetailInfoRow("Dominant Colours", structured.colours.joinToString(", "))
                    } else {
                        ColourPaletteCard(
                            label = "Dominant Colour",
                            hexCode = "—",
                            rgbValue = "—",
                            swatchColor = null,
                        )
                    }
                    Spacer(modifier = Modifier.height(spacing.xs))
                    DetailInfoRow("Lighting & Shadows", structured?.lighting?.ifBlank { "—" } ?: "—")
                    Spacer(modifier = Modifier.height(spacing.xs))
                    SecondaryButton(
                        text = "Open Colour Analysis",
                        onClick = { onNavigateToRoute(SearchAiRoute.COLOUR_ANALYSIS) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // 8. Image Quality
            item(key = ReportSectionKey.IMAGE_QUALITY.name) {
                AnalysisSectionCard(
                    title = "8. Image Quality",
                    subtitle = ReportSectionKey.IMAGE_QUALITY.subtitle,
                    icon = Icons.Outlined.HighQuality,
                    accentColor = CategoryQualityTint,
                    expanded = ReportSectionKey.IMAGE_QUALITY in expanded,
                    onToggleExpand = { onToggleSection(ReportSectionKey.IMAGE_QUALITY) },
                ) {
                    DetailInfoRow("Resolution", displayResolution ?: "—")
                    DetailInfoRow("Quality Summary", structured?.imageQuality?.ifBlank { "—" } ?: "—")
                    DetailInfoRow("File Size", displayFormattedSize ?: "—")
                    DetailInfoRow("Orientation", displayOrientation?.let { "${it}°" } ?: "—")
                }
            }

            item(key = "bottom_pad") {
                Spacer(modifier = Modifier.height(spacing.md))
            }
        }
    }

    if (editingDialogue != null) {
        val initialText = AnalysisFormatter.effectiveDialogueText(editingDialogue, editedDialogues)
        EditDialogueDialog(
            entry = editingDialogue,
            initialText = initialText,
            onSave = { updated -> onSaveDialogueEdit(editingDialogue.dialogueId, updated) },
            onDismiss = onCancelDialogueEdit,
        )
    }
}

@Composable
private fun OverviewStatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0E0F14)
@Composable
private fun AnalysisResultsScreenPreview() {
    SearchAiTheme(darkTheme = true) {
        AnalysisResultsScreen(
            uiState = MainUiState(),
            onBackClick = {},
            onToggleSection = {},
            onExpandAll = {},
            onCollapseAll = {},
            onShareClick = {},
            onExportClick = {},
            onNavigateToRoute = {},
        )
    }
}
