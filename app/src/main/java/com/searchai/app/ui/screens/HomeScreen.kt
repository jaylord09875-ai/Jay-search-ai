package com.searchai.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Landscape
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.searchai.app.domain.model.SavedHistoryReport
import com.searchai.app.ui.components.AnalysisCategoryCard
import com.searchai.app.ui.components.BrandLogoMark
import com.searchai.app.ui.components.EmptyStateView
import com.searchai.app.ui.components.ErrorBanner
import com.searchai.app.ui.components.HistoryCard
import com.searchai.app.ui.components.LocalAiStatusPill
import com.searchai.app.ui.components.UploadImageCard
import com.searchai.app.ui.navigation.SearchAiRoute
import com.searchai.app.ui.state.AnalysisCategoryItem
import com.searchai.app.ui.state.SearchAiCatalog
import com.searchai.app.ui.theme.SearchAiTheme
import com.searchai.app.ui.theme.SearchAiThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    uiState: MainUiState,
    onNavigateToRoute: (String) -> Unit,
    modifier: Modifier = Modifier,
    savedReports: List<SavedHistoryReport> = emptyList(),
    thumbnails: Map<String, Bitmap> = emptyMap(),
    onRequestThumbnail: (String) -> Unit = {},
    onOpenSavedReport: (SavedHistoryReport) -> Unit = {},
) {
    val spacing = SearchAiThemeTokens.spacing
    val categoryPairs = remember { SearchAiCatalog.categories.chunked(2) }
    val recentSavedReports = remember(savedReports) { savedReports.take(3) }
    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.US) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            horizontal = spacing.screenHorizontal,
            vertical = spacing.md,
        ),
        verticalArrangement = Arrangement.spacedBy(spacing.sectionGap),
    ) {
        // Header with branding, logo, local AI status pill, and settings button
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrandLogoMark(size = 38.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.appName,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    LocalAiStatusPill(status = uiState.localEngineStatus)
                }
                IconButton(onClick = { onNavigateToRoute(SearchAiRoute.SETTINGS) }) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Open settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (uiState.errorMessage != null) {
            item(key = "error_banner") {
                ErrorBanner(message = uiState.errorMessage)
            }
        }

        // Welcome section
        item(key = "welcome") {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Understand Every Detail.",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(spacing.xs))
                Text(
                    text = "Discover everything hidden inside your images with advanced AI analysis.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Hero upload card
        item(key = "upload_card") {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                UploadImageCard(
                    onSelectImageClick = { onNavigateToRoute(SearchAiRoute.UPLOAD) },
                    onCameraClick = { onNavigateToRoute(SearchAiRoute.UPLOAD) },
                )
                com.searchai.app.ui.components.SecondaryButton(
                    text = "Compare Multiple Images (Batch)",
                    onClick = { onNavigateToRoute(SearchAiRoute.MULTI_IMAGE) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Two-column Analysis Category Grid rendered smoothly inside the parent LazyColumn
        item(key = "categories_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Analysis Categories",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                TextButton(onClick = { onNavigateToRoute(SearchAiRoute.ANALYSIS) }) {
                    Text(
                        text = "Pipeline",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }

        items(
            items = categoryPairs,
            key = { pair -> pair.joinToString("-") { it.id } },
        ) { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                pair.forEach { category ->
                    AnalysisCategoryCard(
                        title = category.title,
                        description = category.description,
                        icon = categoryIconFor(category),
                        accentColor = category.accentColor,
                        onClick = { onNavigateToRoute(category.destinationRoute) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        // Recent Analysis section
        item(key = "recent_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Recent Analysis",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                TextButton(onClick = { onNavigateToRoute(SearchAiRoute.HISTORY) }) {
                    Text(
                        text = "View All",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (recentSavedReports.isEmpty()) {
            item(key = "recent_empty") {
                EmptyStateView(
                    icon = Icons.Outlined.History,
                    title = "No recent analysis yet",
                    description = "Save completed image analysis reports to reopen, search, and export them offline.",
                    actionLabel = "Select Image",
                    onActionClick = { onNavigateToRoute(SearchAiRoute.UPLOAD) },
                )
            }
        } else {
            items(items = recentSavedReports, key = { it.id }) { report ->
                LaunchedEffect(report.managedImagePath) {
                    if (report.managedImagePath.isNotBlank()) {
                        onRequestThumbnail(report.managedImagePath)
                    }
                }
                HistoryCard(
                    fileName = report.title,
                    dateLabel = dateFormatter.format(Date(report.analysisDateEpochMs)),
                    summary = report.mainSubject.ifBlank { report.imageDescription.ifBlank { report.imageName } },
                    thumbnail = thumbnails[report.managedImagePath],
                    characterCount = report.characterCount,
                    dialogueCount = report.dialogueCount,
                    isFavourite = report.isFavourite,
                    onViewReportClick = { onOpenSavedReport(report) },
                )
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(spacing.xs))
        }
    }
}

private fun categoryIconFor(category: AnalysisCategoryItem): ImageVector = when (category.id) {
    "objects" -> Icons.Outlined.Category
    "characters" -> Icons.Outlined.PersonOutline
    "scene" -> Icons.Outlined.Landscape
    "text" -> Icons.Outlined.TextFields
    "colour" -> Icons.Outlined.ColorLens
    "art_style" -> Icons.Outlined.Brush
    "lighting" -> Icons.Outlined.LightMode
    "quality" -> Icons.Outlined.HighQuality
    else -> Icons.Outlined.AutoAwesome
}

@Preview(showBackground = true, backgroundColor = 0xFF0E0F14)
@Composable
private fun HomeScreenPreview() {
    SearchAiTheme(darkTheme = true) {
        HomeScreen(
            uiState = MainUiState(),
            onNavigateToRoute = {},
        )
    }
}
