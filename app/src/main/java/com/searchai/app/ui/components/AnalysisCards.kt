package com.searchai.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.searchai.app.ai.analysis.CharacterAnalysis
import com.searchai.app.ai.analysis.DialogueEntry
import com.searchai.app.ai.analysis.EmotionLabel
import com.searchai.app.ui.theme.BlueSecondary
import com.searchai.app.ui.theme.CategoryCharacterTint
import com.searchai.app.ui.theme.CategoryTextTint
import com.searchai.app.ui.theme.PurplePrimary
import com.searchai.app.ui.theme.StatusPending
import com.searchai.app.ui.theme.StatusReady

/**
 * Separate card displaying non-identifying visual details for one distinguishable character.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CharacterAnalysisCard(
    character: CharacterAnalysis,
    onCopyNameClick: () -> Unit,
    onCopyDetailsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = character.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "ID: ${character.characterId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                InfoTag(
                    label = "${character.estimatedEmotion} (AI Est.)",
                    accentColor = CategoryCharacterTint,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            DetailInfoRow("Age Group", character.ageGroup)
            if (character.clothing.isNotEmpty()) {
                DetailInfoRow("Clothing", character.clothing.joinToString(", "))
            }
            if (character.accessories.isNotEmpty()) {
                DetailInfoRow("Accessories", character.accessories.joinToString(", "))
            }
            if (character.hairAppearance.isNotBlank()) {
                DetailInfoRow("Hair", character.hairAppearance)
            }
            if (character.facialExpression.isNotBlank()) {
                DetailInfoRow("Expression", character.facialExpression)
            }
            DetailInfoRow(
                "Apparent Emotion",
                "${character.estimatedEmotion} (${character.emotionConfidence}%, AI estimate)",
            )
            if (character.bodyPose.isNotBlank()) {
                DetailInfoRow("Body Posture", character.bodyPose)
            }
            if (character.headDirection.isNotBlank()) {
                DetailInfoRow("Head Direction", character.headDirection)
            }
            if (character.gestures.isNotBlank()) {
                DetailInfoRow("Gestures", character.gestures)
            }
            if (character.position.isNotBlank()) {
                DetailInfoRow("Position", character.position)
            }
            if (character.uncertaintyNotes.isNotEmpty()) {
                DetailInfoRow("Uncertainty", character.uncertaintyNotes.joinToString("; "))
            }
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SecondaryButton(
                    text = "Copy Name",
                    leadingIcon = Icons.Outlined.ContentCopy,
                    onClick = onCopyNameClick,
                )
                SecondaryButton(
                    text = "Copy Details",
                    leadingIcon = Icons.Outlined.ContentCopy,
                    onClick = onCopyDetailsClick,
                )
            }
        }
    }
}

/**
 * Displays a character's estimated visible facial expression clearly marked as an AI estimate.
 */
@Composable
fun EmotionEstimateCard(
    character: CharacterAnalysis,
    modifier: Modifier = Modifier,
) {
    val labelEnum = EmotionLabel.fromRaw(character.estimatedEmotion)
    val level = com.searchai.app.ai.analysis.ConfidenceLevel.fromScore(character.emotionConfidence)
    val tint = when (labelEnum) {
        EmotionLabel.HAPPY -> StatusReady
        EmotionLabel.UNCLEAR -> StatusPending
        EmotionLabel.NEUTRAL -> BlueSecondary
        else -> PurplePrimary
    }
    val fraction = (character.emotionConfidence / 100f).coerceIn(0f, 1f)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${character.characterId} · ${character.name}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                InfoTag(
                    label = "${labelEnum.displayName} · ${level.label}",
                    accentColor = tint,
                )
            }
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = tint,
                trackColor = MaterialTheme.colorScheme.surfaceContainer,
                strokeCap = StrokeCap.Round,
            )
            if (character.facialExpression.isNotBlank()) {
                Text(
                    text = "Expression: ${character.facialExpression}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            if (character.emotionEvidence.isNotBlank()) {
                Text(
                    text = "Visible evidence: ${character.emotionEvidence} (self-est. ${character.emotionConfidence}%)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (character.uncertaintyNotes.isNotEmpty()) {
                Text(
                    text = "Uncertainty: ${character.uncertaintyNotes.joinToString("; ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusPending,
                )
            }
            Text(
                text = "AI expression estimate only — not a confirmed emotional state or probability.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Individual dialogue card with its own Copy, Edit, and Revert actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialogueCard(
    entry: DialogueEntry,
    effectiveText: String,
    isEdited: Boolean,
    onCopyClick: () -> Unit,
    onEditClick: () -> Unit,
    onRevertClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val level = com.searchai.app.ai.analysis.ConfidenceLevel.fromScore(entry.confidence)
    val speakerLabel = buildString {
        if (entry.characterName.isNotBlank()) append(entry.characterName)
        else if (entry.characterId.isNotBlank()) append("Character ${entry.characterId}")
        else append(CharacterAnalysis.UNKNOWN_CHARACTER_NAME)
        if (entry.characterId.isNotBlank() && entry.characterName.isNotBlank()) {
            append(" (${entry.characterId})")
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        border = BorderStroke(
            width = 1.dp,
            color = if (entry.isUncertain) StatusPending.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${entry.dialogueId} · $speakerLabel",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                InfoTag(
                    label = entry.sourceType,
                    accentColor = CategoryTextTint,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (entry.language.isNotBlank()) {
                    InfoTag(label = entry.language, accentColor = BlueSecondary)
                }
                InfoTag(label = "${level.label}: ${entry.confidence}%", accentColor = PurplePrimary)
                if (entry.isUncertain) {
                    InfoTag(label = "Uncertain", accentColor = StatusPending)
                }
                if (isEdited) {
                    InfoTag(label = "Edited", accentColor = StatusReady)
                }
            }

            Text(
                text = effectiveText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (entry.associationEvidence.isNotBlank()) {
                Text(
                    text = "Speaker link: ${entry.associationEvidence}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SecondaryButton(
                    text = "Copy",
                    leadingIcon = Icons.Outlined.ContentCopy,
                    onClick = onCopyClick,
                )
                SecondaryButton(
                    text = "Edit",
                    leadingIcon = Icons.Outlined.Edit,
                    onClick = onEditClick,
                )
                if (isEdited) {
                    SecondaryButton(
                        text = "Revert",
                        leadingIcon = Icons.Outlined.Restore,
                        onClick = onRevertClick,
                    )
                }
            }
        }
    }
}

/**
 * Dialog for editing extracted dialogue without mutating the original AI extraction until saved.
 */
@Composable
fun EditDialogueDialog(
    entry: DialogueEntry,
    initialText: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(entry.dialogueId, initialText) { mutableStateOf(initialText) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = MaterialTheme.shapes.large,
        title = {
            Text(
                text = "Edit Dialogue (${entry.dialogueId})",
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Original AI extraction is preserved separately and can be reverted anytime.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6,
                    shape = MaterialTheme.shapes.medium,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draft) },
                enabled = draft.isNotBlank(),
                shape = MaterialTheme.shapes.small,
            ) {
                Text("Save Edit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
