package com.searchai.app.utils

import com.searchai.app.domain.model.CombinedBatchReport
import com.searchai.app.domain.model.DialogueComparisonEntry
import com.searchai.app.domain.model.ExportFormat
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Formats and exports combined multi-image comparison reports as TXT or JSON,
 * and provides all 4 Module 6 dialogue copy actions preserving original spelling and punctuation.
 */
object BatchReportExporter {
    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun export(report: CombinedBatchReport, format: ExportFormat): String = when (format) {
        ExportFormat.TXT -> exportTxt(report)
        ExportFormat.JSON -> exportJson(report)
    }

    fun exportJson(report: CombinedBatchReport): String = prettyJson.encodeToString(report)

    fun exportTxt(report: CombinedBatchReport): String = buildString {
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(report.createdAtEpochMs))
        appendLine("Search AI — Combined Multi-Image Report")
        appendLine("=======================================")
        appendLine("Batch ID: ${report.batchId}")
        appendLine("Title: ${report.title}")
        appendLine("Date: $dateStr")
        appendLine(
            "Images: ${report.totalImages} total | ${report.completedImages} completed | " +
                "${report.failedImages} failed | ${report.cancelledImages} cancelled",
        )

        appendLine("\n[Individual Reports]")
        report.individualReports.forEach { ind ->
            appendLine("\n--- Image ${ind.imageIndex}: ${ind.imageName} [${ind.status.label}] ---")
            val s = ind.structured
            if (s != null) {
                if (s.mainSubject.isNotBlank()) appendLine("Main Subject: ${s.mainSubject}")
                if (s.imageDescription.isNotBlank()) appendLine("Description: ${s.imageDescription}")
                if (s.objects.isNotEmpty()) appendLine("Objects: ${s.objects.joinToString(", ")}")
                if (s.scene.environment.isNotBlank()) appendLine("Environment: ${s.scene.environment}")
                if (s.scene.background.isNotBlank()) appendLine("Background: ${s.scene.background}")
                if (s.colours.isNotEmpty()) appendLine("Colours: ${s.colours.joinToString(", ")}")
                if (s.lighting.isNotBlank()) appendLine("Lighting: ${s.lighting}")
                if (s.artStyle.isNotBlank()) appendLine("Art Style: ${s.artStyle}")
                if (s.composition.isNotBlank()) appendLine("Composition: ${s.composition}")
                if (s.characters.isNotEmpty()) {
                    appendLine("Characters (${s.characters.size}):")
                    s.characters.forEach { c ->
                        appendLine("  - Img${ind.imageIndex}:${c.characterId} | ${c.name} | ${c.ageGroup} | ${c.estimatedEmotion} (${c.emotionConfidence}%)")
                    }
                }
                if (s.dialogues.isNotEmpty()) {
                    appendLine("Dialogues (${s.dialogues.size}):")
                    s.dialogues.forEach { d ->
                        appendLine("  - [${d.dialogueId}] ${d.characterName}: \"${d.text}\"")
                    }
                }
            } else if (!ind.errorMessage.isNullOrBlank()) {
                appendLine("Error: ${ind.errorMessage}")
            }
            val ocr = ind.ocr
            if (ocr != null && ocr.rawText.isNotBlank()) {
                appendLine("OCR Original:\n${ocr.rawText}")
            }
        }

        val c = report.comparison
        if (c.similarities.isNotEmpty()) {
            appendLine("\n[Similarities]")
            c.similarities.forEach { appendLine("- $it") }
        }
        if (c.differences.isNotEmpty()) {
            appendLine("\n[Differences]")
            c.differences.forEach { appendLine("- $it") }
        }
        if (c.uniqueElements.any { it.items.isNotEmpty() }) {
            appendLine("\n[Unique Elements]")
            c.uniqueElements.filter { it.items.isNotEmpty() }.forEach { group ->
                appendLine("- Image ${group.imageIndex} (${group.imageName}): ${group.items.joinToString(", ")}")
            }
        }
        if (c.characterComparison.isNotEmpty()) {
            appendLine("\n[Character Comparison]")
            c.characterComparison.forEach { cc ->
                appendLine("- ${cc.firstCharacterId} (${cc.firstCharacterName}) vs ${cc.secondCharacterId} (${cc.secondCharacterName}): ${cc.label}")
                if (cc.sharedAttributes.isNotEmpty()) appendLine("  Shared: ${cc.sharedAttributes.joinToString("; ")}")
                if (cc.differentAttributes.isNotEmpty()) appendLine("  Different: ${cc.differentAttributes.joinToString("; ")}")
                if (cc.note.isNotBlank()) appendLine("  Note: ${cc.note}")
            }
        }
        if (c.dialogueComparison.isNotEmpty()) {
            appendLine("\n[Dialogue Comparison (Original Verbatim)]")
            appendLine(formatCombinedDialogueReport(report))
        }
        if (c.uncertainties.isNotEmpty()) {
            appendLine("\n[Uncertainties]")
            c.uncertainties.forEach { appendLine("- $it") }
        }
    }.trimEnd()

    fun formatSingleDialogue(entry: DialogueComparisonEntry): String {
        val speaker = buildString {
            append(entry.characterName.ifBlank { "Unknown Character" })
            if (entry.characterId.isNotBlank()) append(" (${entry.characterId})")
        }
        return "[Image ${entry.imageIndex} · ${entry.dialogueId}] $speaker: \"${entry.originalText}\""
    }

    fun formatDialoguesByImage(report: CombinedBatchReport, imageIndex: Int): String {
        val entries = report.comparison.dialogueComparison.filter { it.imageIndex == imageIndex }
        if (entries.isEmpty()) return ""
        return entries.joinToString("\n\n") { formatSingleDialogue(it) }
    }

    fun formatAllDialogues(report: CombinedBatchReport): String {
        val entries = report.comparison.dialogueComparison
        if (entries.isEmpty()) return ""
        return entries.joinToString("\n\n") { formatSingleDialogue(it) }
    }

    fun formatCombinedDialogueReport(report: CombinedBatchReport): String {
        val grouped = report.comparison.dialogueComparison.groupBy { it.imageIndex }
        if (grouped.isEmpty()) return ""
        return buildString {
            grouped.toSortedMap().forEach { (imageIndex, entries) ->
                val imgName = entries.firstOrNull()?.imageName ?: "Image $imageIndex"
                appendLine("Image $imageIndex ($imgName):")
                entries.forEach { entry ->
                    val uncertainTag = if (entry.isUncertain) " [uncertain]" else ""
                    val langTag = if (entry.language.isNotBlank()) " [${entry.language}]" else ""
                    appendLine(
                        "  - ${entry.dialogueId} | ${entry.characterName}" +
                            "${if (entry.characterId.isNotBlank()) " (${entry.characterId})" else ""}" +
                            "$langTag (${entry.confidence}%)$uncertainTag: \"${entry.originalText}\"",
                    )
                }
                appendLine()
            }
        }.trimEnd()
    }

    fun buildSuggestedFileName(title: String, format: ExportFormat): String {
        val slug = title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(36)
            .ifBlank { "search_ai_batch_report" }
        return "$slug.${format.extension}"
    }
}
