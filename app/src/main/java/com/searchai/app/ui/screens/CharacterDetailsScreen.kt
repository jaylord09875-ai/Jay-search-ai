package com.searchai.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.searchai.app.ai.analysis.CharacterAnalysis
import com.searchai.app.ui.components.CharacterAnalysisCard
import com.searchai.app.ui.components.ImagePreviewCard
import com.searchai.app.ui.components.SearchAIAppBar
import com.searchai.app.ui.theme.SearchAiTheme
import com.searchai.app.ui.theme.SearchAiThemeTokens
import com.searchai.app.utils.AnalysisFormatter

/**
 * Character appearance details screen displaying real separate character cards when available.
 * Never performs face recognition or sensitive identity inference.
 */
@Composable
fun CharacterDetailsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    characters: List<CharacterAnalysis> = emptyList(),
    selectedImage: ImageUploadUiModel = ImageUploadUiModel(),
    onNotifyCopied: (String) -> Unit = {},
) {
    val spacing = SearchAiThemeTokens.spacing
    val context = LocalContext.current

    Column(modifier = modifier.fillMaxSize()) {
        SearchAIAppBar(
            title = "Character Details",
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
            item(key = "preview") {
                ImagePreviewCard(
                    emptyMessage = "No character preview available yet",
                    selectedFileName = selectedImage.metadata?.fileName,
                    selectedMetadataLabel = "Visible pose and appearance attributes only",
                    previewBitmap = selectedImage.previewBitmap,
                    heightDp = 210,
                )
            }

            if (characters.isEmpty()) {
                item(key = "empty_chars") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(
                            text = "No distinguishable characters extracted yet. Run local image analysis to populate individual character cards.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(spacing.cardPadding),
                        )
                    }
                }
            } else {
                items(items = characters, key = { it.characterId }) { character ->
                    CharacterAnalysisCard(
                        character = character,
                        onCopyNameClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText("Character Name", character.name))
                            onNotifyCopied("Character name copied.")
                        },
                        onCopyDetailsClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(
                                ClipData.newPlainText(
                                    "Character Details",
                                    AnalysisFormatter.formatCharacterDetails(character),
                                ),
                            )
                            onNotifyCopied("Character details copied.")
                        },
                    )
                }
            }

            item(key = "privacy_note") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                ) {
                    Text(
                        text = "Search AI describes visible styling and pose only. It does not perform face recognition, real-person identification, or confirmed emotion detection.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0E0F14)
@Composable
private fun CharacterDetailsScreenPreview() {
    SearchAiTheme(darkTheme = true) {
        CharacterDetailsScreen(onBackClick = {})
    }
}
