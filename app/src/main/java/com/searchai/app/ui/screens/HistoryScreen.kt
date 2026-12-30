package com.searchai.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.searchai.app.domain.model.HistoryFilter
import com.searchai.app.domain.model.SavedHistoryReport
import com.searchai.app.ui.components.EmptyStateView
import com.searchai.app.ui.components.HistoryCard
import com.searchai.app.ui.components.SearchAIAppBar
import com.searchai.app.ui.theme.SearchAiTheme
import com.searchai.app.ui.theme.SearchAiThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    historyState: HistoryUiState,
    onSearchQueryChanged: (String) -> Unit,
    onFilterSelected: (HistoryFilter) -> Unit,
    onViewReportClick: (SavedHistoryReport) -> Unit,
    onToggleFavourite: (SavedHistoryReport) -> Unit,
    onRenameClick: (SavedHistoryReport) -> Unit,
    onDeleteItemClick: (SavedHistoryReport) -> Unit,
    onToggleSelect: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onDeleteSelectedClick: () -> Unit,
    onDeleteAllClick: () -> Unit,
    onRequestThumbnail: (String) -> Unit,
    modifier: Modifier = Modifier,
    savedBatchReports: List<com.searchai.app.domain.model.SavedBatchReport> = emptyList(),
    onOpenBatchReport: (com.searchai.app.domain.model.SavedBatchReport) -> Unit = {},
    onDeleteBatchReport: (com.searchai.app.domain.model.SavedBatchReport) -> Unit = {},
) {
    val spacing = SearchAiThemeTokens.spacing
    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.US) }

    Column(modifier = modifier.fillMaxSize()) {
        if (historyState.isSelectionMode) {
            SearchAIAppBar(
                title = "${historyState.selectedIds.size} selected",
                onBackClick = onClearSelection,
                actions = {
                    IconButton(onClick = onSelectAll) {
                        Icon(
                            imageVector = Icons.Outlined.SelectAll,
                            contentDescription = "Select all reports",
                        )
                    }
                    IconButton(onClick = onDeleteSelectedClick) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete selected reports",
                        )
                    }
                },
            )
        } else {
            SearchAIAppBar(
                title = "History",
                actions = {
                    IconButton(
                        onClick = onDeleteAllClick,
                        enabled = historyState.allReports.isNotEmpty(),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = "Delete all reports",
                        )
                    }
                },
            )
        }

        // Offline search field (title, image name, main subject, character name, dialogue)
        OutlinedTextField(
            value = historyState.searchQuery,
            onValueChange = onSearchQueryChanged,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.xs),
            placeholder = {
                Text(
                    text = "Search title, subject, character, or dialogue...",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Search,
                    contentDescription = "Search history",
                )
            },
            trailingIcon = {
                if (historyState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChanged("") }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Clear search",
                        )
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
            ),
        )

        // Filter chips
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items = HistoryFilter.entries, key = { it.name }) { filter ->
                val selected = historyState.selectedFilter == filter
                FilterChip(
                    selected = selected,
                    onClick = { onFilterSelected(filter) },
                    label = {
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                )
            }
        }

        val filteredBatches = remember(savedBatchReports, historyState.searchQuery) {
            val q = historyState.searchQuery.trim()
            if (q.isEmpty()) savedBatchReports
            else savedBatchReports.filter { b ->
                b.title.contains(q, ignoreCase = true) ||
                    b.report.individualReports.any { it.imageName.contains(q, ignoreCase = true) }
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
            if (filteredBatches.isNotEmpty() && !historyState.isSelectionMode) {
                item(key = "section_batch_reports") {
                    SectionHeader("Batch Comparison Reports (${filteredBatches.size})")
                }
                items(items = filteredBatches, key = { "batch_${it.id}" }) { batch ->
                    HistoryCard(
                        fileName = batch.title,
                        dateLabel = dateFormatter.format(Date(batch.createdAtEpochMs)),
                        summary = "${batch.completedImages}/${batch.totalImages} completed" +
                            if (batch.failedImages > 0) " · ${batch.failedImages} failed" else "",
                        thumbnail = batch.thumbnailPaths.firstOrNull()?.let { historyState.thumbnails[it] },
                        onViewReportClick = { onOpenBatchReport(batch) },
                        onDeleteClick = { onDeleteBatchReport(batch) },
                    )
                }
            }

            if (historyState.filteredReports.isEmpty() && filteredBatches.isEmpty()) {
                item(key = "history_empty") {
                    EmptyStateView(
                        icon = Icons.Outlined.History,
                        title = if (historyState.searchQuery.isNotBlank() ||
                            historyState.selectedFilter != HistoryFilter.ALL
                        ) {
                            "No matching reports"
                        } else {
                            "No saved reports yet"
                        },
                        description = if (historyState.searchQuery.isNotBlank() ||
                            historyState.selectedFilter != HistoryFilter.ALL
                        ) {
                            "Try clearing your search query or switching filter tabs."
                        } else {
                            "Save a completed image analysis report to view, search, and export it offline anytime."
                        },
                    )
                }
            } else {
                val favourites = historyState.favouriteReports
                val recent = historyState.recentReports
                val older = historyState.olderReports

                if (favourites.isNotEmpty()) {
                    item(key = "section_favourites") {
                        SectionHeader("Favourites (${favourites.size})")
                    }
                    items(items = favourites, key = { "fav_${it.id}" }) { report ->
                        ReportRowItem(
                            report = report,
                            historyState = historyState,
                            dateFormatter = dateFormatter,
                            onRequestThumbnail = onRequestThumbnail,
                            onViewReportClick = onViewReportClick,
                            onToggleFavourite = onToggleFavourite,
                            onRenameClick = onRenameClick,
                            onDeleteItemClick = onDeleteItemClick,
                            onToggleSelect = onToggleSelect,
                        )
                    }
                }

                if (recent.isNotEmpty()) {
                    item(key = "section_recent") {
                        SectionHeader("Recent (${recent.size})")
                    }
                    items(items = recent, key = { "rec_${it.id}" }) { report ->
                        ReportRowItem(
                            report = report,
                            historyState = historyState,
                            dateFormatter = dateFormatter,
                            onRequestThumbnail = onRequestThumbnail,
                            onViewReportClick = onViewReportClick,
                            onToggleFavourite = onToggleFavourite,
                            onRenameClick = onRenameClick,
                            onDeleteItemClick = onDeleteItemClick,
                            onToggleSelect = onToggleSelect,
                        )
                    }
                }

                if (older.isNotEmpty()) {
                    item(key = "section_older") {
                        SectionHeader("Older (${older.size})")
                    }
                    items(items = older, key = { "old_${it.id}" }) { report ->
                        ReportRowItem(
                            report = report,
                            historyState = historyState,
                            dateFormatter = dateFormatter,
                            onRequestThumbnail = onRequestThumbnail,
                            onViewReportClick = onViewReportClick,
                            onToggleFavourite = onToggleFavourite,
                            onRenameClick = onRenameClick,
                            onDeleteItemClick = onDeleteItemClick,
                            onToggleSelect = onToggleSelect,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun ReportRowItem(
    report: SavedHistoryReport,
    historyState: HistoryUiState,
    dateFormatter: SimpleDateFormat,
    onRequestThumbnail: (String) -> Unit,
    onViewReportClick: (SavedHistoryReport) -> Unit,
    onToggleFavourite: (SavedHistoryReport) -> Unit,
    onRenameClick: (SavedHistoryReport) -> Unit,
    onDeleteItemClick: (SavedHistoryReport) -> Unit,
    onToggleSelect: (Long) -> Unit,
) {
    LaunchedEffect(report.managedImagePath) {
        if (report.managedImagePath.isNotBlank()) {
            onRequestThumbnail(report.managedImagePath)
        }
    }
    HistoryCard(
        fileName = report.title,
        dateLabel = dateFormatter.format(Date(report.analysisDateEpochMs)),
        summary = report.mainSubject.ifBlank { report.imageDescription.ifBlank { report.imageName } },
        thumbnail = historyState.thumbnails[report.managedImagePath],
        characterCount = report.characterCount,
        dialogueCount = report.dialogueCount,
        isFavourite = report.isFavourite,
        isSelectionMode = historyState.isSelectionMode,
        isSelected = report.id in historyState.selectedIds,
        onViewReportClick = { onViewReportClick(report) },
        onToggleSelect = { onToggleSelect(report.id) },
        onToggleFavourite = { onToggleFavourite(report) },
        onRenameClick = { onRenameClick(report) },
        onDeleteClick = { onDeleteItemClick(report) },
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0E0F14)
@Composable
private fun HistoryScreenPreview() {
    SearchAiTheme(darkTheme = true) {
        HistoryScreen(
            historyState = HistoryUiState(),
            onSearchQueryChanged = {},
            onFilterSelected = {},
            onViewReportClick = {},
            onToggleFavourite = {},
            onRenameClick = {},
            onDeleteItemClick = {},
            onToggleSelect = {},
            onSelectAll = {},
            onClearSelection = {},
            onDeleteSelectedClick = {},
            onDeleteAllClick = {},
            onRequestThumbnail = {},
        )
    }
}
