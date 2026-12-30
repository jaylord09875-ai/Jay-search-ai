package com.searchai.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.searchai.app.ai.engine.LocalEngineStatus
import com.searchai.app.ai.model.ModelStatus
import com.searchai.app.data.image.ImageMetadataReader
import com.searchai.app.ui.components.SearchAIAppBar
import com.searchai.app.ui.theme.SearchAiTheme
import com.searchai.app.ui.theme.SearchAiThemeTokens
import com.searchai.app.utils.AppConstants

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onCycleAppearance: () -> Unit,
    onCycleLanguage: () -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onOpenHistory: () -> Unit,
    onClearHistoryClick: () -> Unit,
    onShowInfoDialog: (title: String, message: String) -> Unit,
    modifier: Modifier = Modifier,
    localAiState: LocalAiUiState = LocalAiUiState(),
    onOpenModelManagement: () -> Unit = {},
    savedReportsCount: Int? = null,
    cachedImagesCount: Int? = null,
) {
    val spacing = SearchAiThemeTokens.spacing
    val installStatusLabel = localAiState.modelStatus.label
    val progressLabel = when {
        localAiState.modelStatus == ModelStatus.DOWNLOADING ->
            "${localAiState.downloadProgress.percentage}% downloading"
        localAiState.isInstalledOrLoaded -> "100% verified"
        localAiState.downloadProgress.downloadedBytes > 0L ->
            "${localAiState.downloadProgress.percentage}% paused"
        else -> "Not downloaded"
    }
    val freeStorageLabel = ImageMetadataReader.formatFileSize(
        localAiState.compatibility?.availableStorageBytes,
    ) ?: "Pending check"

    Column(modifier = modifier.fillMaxSize()) {
        SearchAIAppBar(title = "Settings")

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = spacing.screenHorizontal,
                vertical = spacing.md,
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.sectionGap),
        ) {
            // GENERAL
            item(key = "general_section") {
                SettingsGroup(title = "General") {
                    SettingsRow(
                        icon = Icons.Outlined.DarkMode,
                        title = "Appearance",
                        subtitle = uiState.appearanceMode.label,
                        onClick = onCycleAppearance,
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Language,
                        title = "Language",
                        subtitle = uiState.selectedLanguage,
                        onClick = onCycleLanguage,
                    )
                    SettingsDivider()
                    SettingsToggleRow(
                        icon = Icons.Outlined.Vibration,
                        title = "Haptic feedback",
                        subtitle = if (uiState.hapticsEnabled) "Enabled" else "Disabled",
                        checked = uiState.hapticsEnabled,
                        onCheckedChange = onToggleHaptics,
                    )
                }
            }

            // LOCAL AI (live real model manager & runtime status)
            item(key = "local_ai_section") {
                SettingsGroup(title = "Local AI") {
                    SettingsRow(
                        icon = Icons.Outlined.Memory,
                        title = "Manage Local AI Model",
                        subtitle = "${localAiState.modelName} · $installStatusLabel",
                        onClick = onOpenModelManagement,
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Info,
                        title = "Runtime name",
                        subtitle = localAiState.runtimeName,
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Storage,
                        title = "Download progress",
                        subtitle = progressLabel,
                        onClick = onOpenModelManagement,
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Memory,
                        title = "Execution backend",
                        subtitle = localAiState.activeBackend?.name ?: "Not loaded (default: ${localAiState.preferredBackend.name})",
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Memory,
                        title = "Inference status",
                        subtitle = when {
                            localAiState.isRunningInference -> "Running local inference"
                            localAiState.isModelReady -> "Ready offline"
                            else -> "Idle"
                        },
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.PhoneAndroid,
                        title = "Device compatibility",
                        subtitle = localAiState.compatibility?.summaryMessage ?: "Checking device…",
                        onClick = onOpenModelManagement,
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Storage,
                        title = "Free internal storage",
                        subtitle = freeStorageLabel,
                    )
                }
            }

            // STORAGE
            item(key = "storage_section") {
                SettingsGroup(title = "Storage") {
                    SettingsRow(
                        icon = Icons.Outlined.FolderOpen,
                        title = "Analysis history",
                        subtitle = "${savedReportsCount ?: uiState.historyItems.size} saved entries",
                        onClick = onOpenHistory,
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.DeleteOutline,
                        title = "Cached images",
                        subtitle = when {
                            cachedImagesCount == null -> "Manage saved history images"
                            cachedImagesCount == 0 -> "No saved history images"
                            cachedImagesCount == 1 -> "1 private history image (tap to clear all)"
                            else -> "$cachedImagesCount private history images (tap to clear all)"
                        },
                        onClick = onClearHistoryClick,
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Storage,
                        title = "Storage information",
                        subtitle = "Local-only Room database (${AppConstants.DATABASE_NAME})",
                    )
                }
            }

            // ABOUT
            item(key = "about_section") {
                SettingsGroup(title = "About") {
                    SettingsRow(
                        icon = Icons.Outlined.Info,
                        title = "Application name",
                        subtitle = uiState.appName,
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Info,
                        title = "Application version",
                        subtitle = uiState.appVersion,
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.PrivacyTip,
                        title = "Privacy information",
                        subtitle = "Local-first architecture, zero cloud APIs",
                        onClick = {
                            onShowInfoDialog(
                                "Privacy Information",
                                "All image inference executes 100% locally offline via LiteRT-LM. Network access is used exclusively if you confirm downloading the official Gemma 4 E2B model from Hugging Face. Zero cloud AI APIs or image uploads.",
                            )
                        },
                    )
                    SettingsDivider()
                    SettingsRow(
                        icon = Icons.Outlined.Info,
                        title = "About Search AI",
                        subtitle = "On-device image understanding workspace",
                        onClick = {
                            onShowInfoDialog(
                                "About Search AI",
                                "Search AI v${uiState.appVersion}\n\nStep 2 provides the native Jetpack Compose UI, navigation, and frontend state architecture.",
                            )
                        },
                    )
                }
            }

            item(key = "bottom_space") {
                Spacer(modifier = Modifier.height(spacing.xs))
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onClick != null) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 52.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF0E0F14)
@Composable
private fun SettingsScreenPreview() {
    SearchAiTheme(darkTheme = true) {
        SettingsScreen(
            uiState = MainUiState(),
            onCycleAppearance = {},
            onCycleLanguage = {},
            onToggleHaptics = {},
            onOpenHistory = {},
            onClearHistoryClick = {},
            onShowInfoDialog = { _, _ -> },
        )
    }
}
