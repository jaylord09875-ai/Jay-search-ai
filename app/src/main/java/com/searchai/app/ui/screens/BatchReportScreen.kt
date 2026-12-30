package com.searchai.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.searchai.app.domain.model.BatchItemStatus
import com.searchai.app.domain.model.BatchReportTab
import com.searchai.app.domain.model.CombinedBatchReport
import com.searchai.app.domain.model.ExportFormat
import com.searchai.app.ui.components.DetailInfoRow
import com.searchai.app.ui.components.EmptyStateView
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
import com.searchai.app.utils.BatchReportExporter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BatchReportScreen(
    report: CombinedBatchReport?,
    activeTab: BatchReportTab,
    thumbnails: Map<String, Bitmap>,
    onBackClick: () -> Unit,
    onSelectTab: (BatchReportTab) -> Unit,
    onSaveClick: () -> Unit,
    onExportClick: (ExportFormat) -> Unit,
    onShareClick: () -> Unit,
    onRequestThumbnail: (String?) -> Unit,
    onNotifyCopied: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = SearchAiThemeTokens.spacing
    val context = LocalContext.current

    val copyText: (String, String, String) -> Unit = { label, text, msg ->
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (cb != null && text.isNotBlank()) {
            cb.setPrimaryClip(ClipData.newPlainText(label, text))
            onNotifyCopied(msg)
        } else {
            onNotifyCopied("Nothing available to copy.")
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SearchAIAppBar(
            title = "Combined Report",
            onBackClick = onBackClick,
            actions = {
                if (report != null) {
                    IconButton(onClick = onSaveClick) {
                        Icon(Icons.Outlined.Save, contentDescription = "Save batch report")
                    }
                    IconButton(onClick = onShareClick) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share batch report")
                    }
                }
            },
        )

        if (report == null) {
            EmptyStateView(
                icon = Icons.Outlined.Image,
                title = "No combined report ready",
                description = "Run multi-image batch analysis to generate a comparison report.",
                modifier = Modifier.padding(spacing.screenHorizontal),
            )
            return@Column
        }

        // Exact 7 tabs required by Module 8
        val selectedIndex = BatchReportTab.entries.indexOf(activeTab).coerceAtLeast(0)
        ScrollableTabRow(
            selectedTabIndex = selectedIndex,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
            edgePadding = spacing.screenHorizontal,
        ) {
            BatchReportTab.entries.forEach { tab ->
                Tab(
                    selected = tab == activeTab,
                    onClick = { onSelectTab(tab) },
                    text = { Text(tab.label, style = MaterialTheme.typography.labelLarge) },
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = spacing.screenHorizontal,
                vertical = spacing.md,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            // Action bar on every tab
            item(key = "batch_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        PrimaryButton(
                            text = "Copy Combined",
                            leadingIcon = Icons.Outlined.ContentCopy,
                            onClick = {
                                copyText(
                                    "Combined Report",
                                    BatchReportExporter.exportTxt(report),
                                    "Combined report copied.",
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Save",
                            leadingIcon = Icons.Outlined.Save,
                            onClick = onSaveClick,
                            modifier = Modifier.weight(0.65f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        SecondaryButton(
                            text = "Export TXT",
                            leadingIcon = Icons.Outlined.FileDownload,
                            onClick = { onExportClick(ExportFormat.TXT) },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Export JSON",
                            leadingIcon = Icons.Outlined.FileDownload,
                            onClick = { onExportClick(ExportFormat.JSON) },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Share",
                            leadingIcon = Icons.Outlined.Share,
                            onClick = onShareClick,
                            modifier = Modifier.weight(0.8f),
                        )
                    }
                }
            }

            when (activeTab) {
                BatchReportTab.ALL_IMAGES -> {
                    item(key = "all_summary") {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            InfoTag(label = "Total: ${report.totalImages}", accentColor = PurplePrimary)
                            InfoTag(label = "Completed: ${report.completedImages}", accentColor = StatusReady)
                            InfoTag(label = "Failed: ${report.failedImages}", accentColor = StatusError)
                            if (report.cancelledImages > 0) InfoTag(label = "Cancelled: ${report.cancelledImages}", accentColor = StatusPending)
                        }
                    }
                    items(items = report.individualReports, key = { "all_${it.itemId}" }) { ind ->
                        LaunchedEffect(ind.managedImagePath) {
                            if (ind.managedImagePath.isNotBlank()) onRequestThumbnail(ind.managedImagePath)
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val bmp = thumbnails[ind.managedImagePath]
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = ind.imageName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    } else {
                                        Icon(Icons.Outlined.Image, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("Image ${ind.imageIndex}: ${ind.imageName}", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        ind.structured?.mainSubject?.ifBlank { ind.structured.imageDescription.take(90) }
                                            ?: ind.errorMessage
                                            ?: "No summary available",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    InfoTag(
                                        label = ind.status.label,
                                        accentColor = if (ind.status == BatchItemStatus.COMPLETED) StatusReady else StatusError,
                                    )
                                }
                            }
                        }
                    }
                }

                BatchReportTab.INDIVIDUAL_RESULTS -> {
                    items(items = report.individualReports, key = { "ind_${it.itemId}" }) { ind ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Image ${ind.imageIndex}: ${ind.imageName}", style = MaterialTheme.typography.titleMedium)
                                val s = ind.structured
                                if (s != null) {
                                    DetailInfoRow("Main Subject", s.mainSubject.ifBlank { "—" })
                                    DetailInfoRow("Description", s.imageDescription.ifBlank { "—" })
                                    if (s.objects.isNotEmpty()) DetailInfoRow("Objects", s.objects.joinToString(", "))
                                    if (s.scene.environment.isNotBlank()) DetailInfoRow("Environment", s.scene.environment)
                                    if (s.scene.background.isNotBlank()) DetailInfoRow("Background", s.scene.background)
                                    if (s.colours.isNotEmpty()) DetailInfoRow("Colours", s.colours.joinToString(", "))
                                    if (s.lighting.isNotBlank()) DetailInfoRow("Lighting", s.lighting)
                                    if (s.artStyle.isNotBlank()) DetailInfoRow("Art Style", s.artStyle)
                                    if (s.composition.isNotBlank()) DetailInfoRow("Composition", s.composition)
                                    DetailInfoRow("Characters", s.characters.size.toString())
                                    DetailInfoRow("Dialogues", s.dialogues.size.toString())
                                    if (!s.uncertainties.isNullOrEmpty()) {
                                        DetailInfoRow("Uncertainties", s.uncertainties.joinToString("; "))
                                    }
                                } else {
                                    ErrorBanner(ind.errorMessage ?: "Image analysis incomplete or failed.")
                                }
                                if (ind.ocr != null && ind.ocr.rawText.isNotBlank()) {
                                    DetailInfoRow("OCR Original", ind.ocr.rawText)
                                }
                            }
                        }
                    }
                }

                BatchReportTab.CHARACTER_COMPARISON -> {
                    val comparisons = report.comparison.characterComparison
                    if (comparisons.isEmpty()) {
                        item {
                            Text(
                                "No cross-image character pairs available to compare.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        items(items = comparisons) { cc ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "${cc.firstCharacterId} (${cc.firstCharacterName}) vs ${cc.secondCharacterId} (${cc.secondCharacterName})",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    InfoTag(
                                        label = cc.label,
                                        accentColor = if (cc.label.contains("similar", ignoreCase = true)) StatusPending else BlueSecondary,
                                    )
                                    if (cc.sharedAttributes.isNotEmpty()) {
                                        DetailInfoRow("Shared", cc.sharedAttributes.joinToString("; "))
                                    }
                                    if (cc.differentAttributes.isNotEmpty()) {
                                        DetailInfoRow("Different", cc.differentAttributes.joinToString("; "))
                                    }
                                    if (cc.note.isNotBlank()) {
                                        Text(cc.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                BatchReportTab.DIALOGUE_COMPARISON -> {
                    val dialogues = report.comparison.dialogueComparison
                    item(key = "dlg_copy_bar") {
                        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SecondaryButton(
                                    text = "Copy All Dialogues",
                                    leadingIcon = Icons.Outlined.ContentCopy,
                                    enabled = dialogues.isNotEmpty(),
                                    onClick = { copyText("All Batch Dialogues", BatchReportExporter.formatAllDialogues(report), "All dialogues copied.") },
                                )
                                SecondaryButton(
                                    text = "Copy Combined Dialogue Report",
                                    leadingIcon = Icons.Outlined.ContentCopy,
                                    enabled = dialogues.isNotEmpty(),
                                    onClick = { copyText("Combined Dialogue Report", BatchReportExporter.formatCombinedDialogueReport(report), "Combined dialogue report copied.") },
                                )
                            }
                            val indices = dialogues.map { it.imageIndex }.distinct().sorted()
                            if (indices.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    indices.forEach { imgIdx ->
                                        SecondaryButton(
                                            text = "Copy Img $imgIdx",
                                            leadingIcon = Icons.Outlined.ContentCopy,
                                            onClick = {
                                                copyText(
                                                    "Image $imgIdx Dialogues",
                                                    BatchReportExporter.formatDialoguesByImage(report, imgIdx),
                                                    "Image $imgIdx dialogues copied.",
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (dialogues.isEmpty()) {
                        item {
                            Text(
                                "No visible dialogue extracted across these images.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        items(items = dialogues) { d ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, if (d.isUncertain) StatusPending.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Image ${d.imageIndex} · ${d.dialogueId} · ${d.characterName}${if (d.characterId.isNotBlank()) " (${d.characterId})" else ""}", style = MaterialTheme.typography.titleSmall)
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (d.language.isNotBlank()) InfoTag(label = d.language, accentColor = BlueSecondary)
                                        InfoTag(label = "Confidence: ${d.confidence}%", accentColor = PurplePrimary)
                                        if (d.isUncertain) InfoTag(label = "Uncertain", accentColor = StatusPending)
                                    }
                                    Text(d.originalText, style = MaterialTheme.typography.bodyLarge)
                                    SecondaryButton(
                                        text = "Copy Dialogue",
                                        leadingIcon = Icons.Outlined.ContentCopy,
                                        onClick = { copyText("Dialogue", BatchReportExporter.formatSingleDialogue(d), "Dialogue copied.") },
                                    )
                                }
                            }
                        }
                    }
                }

                BatchReportTab.SIMILARITIES -> {
                    val itemsList = report.comparison.similarities
                    if (itemsList.isEmpty()) {
                        item {
                            Text("No confirmed similarities found across analysed images.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        items(items = itemsList) { sim ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, StatusReady.copy(alpha = 0.35f)),
                            ) {
                                Text(sim, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
                            }
                        }
                    }
                }

                BatchReportTab.DIFFERENCES -> {
                    val diffs = report.comparison.differences
                    if (diffs.isEmpty()) {
                        item {
                            Text("No differences reported across analysed images.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        items(items = diffs) { diff ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, PurplePrimary.copy(alpha = 0.35f)),
                            ) {
                                Text(diff, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
                            }
                        }
                    }
                    val uniques = report.comparison.uniqueElements.filter { it.items.isNotEmpty() }
                    if (uniques.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Unique Elements Per Image", style = MaterialTheme.typography.titleMedium)
                        }
                        items(items = uniques) { group ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text("Image ${group.imageIndex}: ${group.imageName}", style = MaterialTheme.typography.titleSmall)
                                    Text(group.items.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                BatchReportTab.COMBINED_REPORT -> {
                    item(key = "combined_meta") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(report.title, style = MaterialTheme.typography.titleMedium)
                                DetailInfoRow("Batch ID", report.batchId)
                                DetailInfoRow("Total Images", report.totalImages.toString())
                                DetailInfoRow("Completed", report.completedImages.toString())
                                DetailInfoRow("Failed", report.failedImages.toString())
                                DetailInfoRow("Cancelled", report.cancelledImages.toString())
                            }
                        }
                    }
                    if (report.comparison.aspectBreakdown.isNotEmpty()) {
                        item { Text("12-Dimension Comparison", style = MaterialTheme.typography.titleMedium) }
                        items(items = report.comparison.aspectBreakdown) { asp ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(asp.aspect, style = MaterialTheme.typography.titleSmall)
                                    asp.imageValues.forEach { (k, v) -> DetailInfoRow(k, v) }
                                    Text(asp.summary, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                    if (report.comparison.uncertainties.isNotEmpty()) {
                        item {
                            ErrorBanner("Uncertainties: " + report.comparison.uncertainties.joinToString(" · "))
                        }
                    }
                }
            }
        }
    }
}
