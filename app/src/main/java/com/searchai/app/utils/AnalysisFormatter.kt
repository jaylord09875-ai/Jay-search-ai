package com.searchai.app.utils

import com.searchai.app.ai.analysis.CharacterAnalysis
import com.searchai.app.ai.analysis.DialogueEntry
import com.searchai.app.ai.analysis.OcrAnalysisOutput
import com.searchai.app.ai.analysis.ParsedAiResponse

/**
 * Pure formatting helpers for Module 4 copy actions.
 */
object AnalysisFormatter {
    fun effectiveDialogueText(
        entry: DialogueEntry,
        editedDialogues: Map<String, String>,
    ): String = editedDialogues[entry.dialogueId] ?: entry.text

    fun formatSingleDialogue(
        entry: DialogueEntry,
        editedDialogues: Map<String, String> = emptyMap(),
    ): String {
        val text = effectiveDialogueText(entry, editedDialogues)
        val speaker = entry.characterName.ifBlank { entry.characterId.ifBlank { "Unattributed" } }
        return "$speaker: \"$text\""
    }

    fun formatAllDialogues(
        dialogues: List<DialogueEntry>,
        editedDialogues: Map<String, String> = emptyMap(),
    ): String {
        if (dialogues.isEmpty()) return ""
        return dialogues.joinToString("\n\n") { entry ->
            val editedTag = if (editedDialogues.containsKey(entry.dialogueId)) " [edited]" else ""
            "[${entry.dialogueId}]$editedTag ${formatSingleDialogue(entry, editedDialogues)}"
        }
    }

    fun formatCharacterDetails(character: CharacterAnalysis): String = buildString {
        appendLine("Character ID: ${character.characterId}")
        appendLine("Name: ${character.name}")
        appendLine("Approximate Age Group: ${character.ageGroup}")
        if (character.clothing.isNotEmpty()) {
            appendLine("Clothing: ${character.clothing.joinToString(", ")}")
        }
        if (character.accessories.isNotEmpty()) {
            appendLine("Accessories: ${character.accessories.joinToString(", ")}")
        }
        if (character.hairAppearance.isNotBlank()) {
            appendLine("Hair: ${character.hairAppearance}")
        }
        if (character.facialExpression.isNotBlank()) {
            appendLine("Visible Facial Expression: ${character.facialExpression}")
        }
        appendLine("Estimated Emotion (AI Estimate): ${character.estimatedEmotion} (${character.emotionConfidence}%)")
        if (character.emotionEvidence.isNotBlank()) {
            appendLine("Emotion Evidence: ${character.emotionEvidence}")
        }
        if (character.bodyPose.isNotBlank()) {
            appendLine("Body Pose: ${character.bodyPose}")
        }
        if (character.headDirection.isNotBlank()) {
            appendLine("Head Direction: ${character.headDirection}")
        }
        if (character.gestures.isNotBlank()) {
            appendLine("Gestures: ${character.gestures}")
        }
        if (character.position.isNotBlank()) {
            appendLine("Position: ${character.position}")
        }
        if (character.uncertaintyNotes.isNotEmpty()) {
            appendLine("Uncertainty Notes: ${character.uncertaintyNotes.joinToString("; ")}")
        }
    }.trimEnd()

    fun formatAllAnalysis(
        response: ParsedAiResponse?,
        ocrOutput: OcrAnalysisOutput?,
        editedDialogues: Map<String, String> = emptyMap(),
    ): String = buildString {
        appendLine("Search AI — Local Analysis Report")
        appendLine("================================")
        val s = response?.structured
        if (s != null) {
            if (s.imageDescription.isNotBlank()) {
                appendLine("\n[Image Overview]")
                appendLine(s.imageDescription)
            }
            if (s.mainSubject.isNotBlank()) appendLine("Main Subject: ${s.mainSubject}")
            if (s.secondarySubjects.isNotEmpty()) {
                appendLine("Secondary Subjects: ${s.secondarySubjects.joinToString(", ")}")
            }
            if (s.artStyle.isNotBlank()) appendLine("Art Style: ${s.artStyle}")
            if (s.cameraPerspective.isNotBlank()) appendLine("Camera Perspective: ${s.cameraPerspective}")
            if (s.composition.isNotBlank()) appendLine("Composition: ${s.composition}")

            if (s.objects.isNotEmpty() || s.scene.environment.isNotBlank() || s.actionsAndGestures.isNotEmpty()) {
                appendLine("\n[Objects & Scene]")
                if (s.objects.isNotEmpty()) appendLine("Objects: ${s.objects.joinToString(", ")}")
                if (s.foregroundObjects.isNotEmpty()) appendLine("Foreground Objects: ${s.foregroundObjects.joinToString(", ")}")
                if (s.backgroundObjects.isNotEmpty()) appendLine("Background Objects: ${s.backgroundObjects.joinToString(", ")}")
                if (s.actionsAndGestures.isNotEmpty()) appendLine("Actions & Gestures: ${s.actionsAndGestures.joinToString(", ")}")
                if (s.scene.environment.isNotBlank()) appendLine("Environment: ${s.scene.environment}")
                if (s.scene.foreground.isNotBlank()) appendLine("Foreground: ${s.scene.foreground}")
                if (s.scene.background.isNotBlank()) appendLine("Background: ${s.scene.background}")
            }

            if (s.characters.isNotEmpty()) {
                appendLine("\n[Characters (${s.characters.size})]")
                s.characters.forEach { character ->
                    appendLine(formatCharacterDetails(character))
                    appendLine()
                }
            }

            if (s.dialogues.isNotEmpty()) {
                appendLine("[Dialogues]")
                s.dialogues.forEach { entry ->
                    val editedTag = if (editedDialogues.containsKey(entry.dialogueId)) " [edited]" else ""
                    appendLine("[${entry.dialogueId}]$editedTag ${formatSingleDialogue(entry, editedDialogues)}")
                    if (entry.associationEvidence.isNotBlank()) {
                        appendLine("  Association: ${entry.associationEvidence}")
                    }
                    if (entry.isUncertain) appendLine("  Note: Uncertain extraction or attribution.")
                }
            }

            if (s.colours.isNotEmpty() || s.lighting.isNotBlank()) {
                appendLine("\n[Colours & Lighting]")
                if (s.colours.isNotEmpty()) appendLine("Colours: ${s.colours.joinToString(", ")}")
                if (s.lighting.isNotBlank()) appendLine("Lighting: ${s.lighting}")
            }

            if (s.imageQuality.isNotBlank()) {
                appendLine("\n[Image Quality]")
                appendLine(s.imageQuality)
            }

            if (s.uncertainties.isNotEmpty()) {
                appendLine("\n[Uncertainties]")
                s.uncertainties.forEach { appendLine("- $it") }
            }

            val vr = s.validationReport
            if (vr != null && vr.warnings.isNotEmpty()) {
                appendLine("\n[Validation Notes]")
                vr.warnings.forEach { appendLine("- $it") }
            }
        } else if (response != null && response.rawText.isNotBlank()) {
            appendLine("\n[Raw AI Output]")
            appendLine(response.rawText)
        }

        if (ocrOutput != null && ocrOutput.rawText.isNotBlank()) {
            appendLine("\n[Local OCR Original (${ocrOutput.engineName})]")
            appendLine(ocrOutput.rawText)
        }
    }.trimEnd()
}
