package com.searchai.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.searchai.app.ai.analysis.OcrAnalysisOutput
import com.searchai.app.ui.components.EmptyStateView
import com.searchai.app.ui.components.ErrorBanner
import com.searchai.app.ui.components.InfoTag
import com.searchai.app.ui.components.PrimaryButton
import com.searchai.app.ui.components.SearchAIAppBar
import com.searchai.app.ui.components.SecondaryButton
import com.searchai.app.ui.theme.CategoryTextTint
import com.searchai.app.ui.theme.SearchAiTheme
import com.searchai.app.ui.theme.SearchAiThemeTokens

@Composable
fun OcrResultsScreen(
    uiState: MainUiState,
    onBackClick: () -> Unit,
    onMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    ocrOutput: OcrAnalysisOutput? = null,
    isRunningOcr: Boolean = false,
    ocrErrorMessage: String? = null,
    hasValidImage: Boolean = false,
    onRunLocalOcr: () -> Unit = {},
) {
    val spacing = SearchAiThemeTokens.spacing
    val context = LocalContext.current
    val extractedText = ocrOutput?.rawText ?: uiState.extractedOcrText
    val hasText = extractedText.isNotBlank()
    val languageLabel = ocrOutput?.detectedLanguages?.joinToString(", ")?.ifBlank { "Undetected" }
        ?: uiState.detectedOcrLanguage

    Column(modifier = modifier.fillMaxSize()) {
        SearchAIAppBar(
            title = "OCR Results",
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
            if (ocrErrorMessage != null) {
                item(key = "ocr_error") {
                    ErrorBanner(message = ocrErrorMessage)
                }
            }

            item(key = "language_bar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Detected Language",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    InfoTag(
                        label = languageLabel,
                        accentColor = CategoryTextTint,
                    )
                }
            }

            item(key = "run_ocr_button") {
                PrimaryButton(
                    text = if (isRunningOcr) "Running Offline OCR…" else "Run Local OCR",
                    leadingIcon = Icons.Outlined.DocumentScanner,
                    enabled = !isRunningOcr && hasValidImage,
                    onClick = onRunLocalOcr,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item(key = "text_panel") {
                if (!hasText) {
                    EmptyStateView(
                        icon = Icons.Outlined.TextFields,
                        title = if (ocrOutput != null) "No readable text found" else "No extracted text yet",
                        description = if (ocrOutput != null) {
                            "Bundled offline ML Kit OCR scanned this image and detected no readable text."
                        } else {
                            "Select an image and tap Run Local OCR to extract visible text offline without altering spelling or punctuation."
                        },
                    )
                } else {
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
                        ) {
                            Text(
                                text = "Extracted Text (Verbatim)",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            ocrOutput?.engineName?.let { engine ->
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "$engine · ${ocrOutput.durationMs} ms",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.height(spacing.sm))
                            SelectionContainer {
                                Text(
                                    text = extractedText,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "copy_all") {
                SecondaryButton(
                    text = "Copy All",
                    leadingIcon = Icons.Outlined.ContentCopy,
                    enabled = hasText,
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("OCR Text", extractedText))
                        onMessage("Extracted text copied.")
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0E0F14)
@Composable
private fun OcrResultsScreenPreview() {
    SearchAiTheme(darkTheme = true) {
        OcrResultsScreen(
            uiState = MainUiState(),
            onBackClick = {},
            onMessage = {},
        )
    }
}
