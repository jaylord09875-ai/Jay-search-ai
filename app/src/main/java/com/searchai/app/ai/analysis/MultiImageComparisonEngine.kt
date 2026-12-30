package com.searchai.app.ai.analysis

import com.searchai.app.domain.model.BatchItemStatus
import com.searchai.app.domain.model.CharacterComparisonEntry
import com.searchai.app.domain.model.CombinedBatchReport
import com.searchai.app.domain.model.ComparisonAspect
import com.searchai.app.domain.model.DialogueComparisonEntry
import com.searchai.app.domain.model.IndividualBatchReport
import com.searchai.app.domain.model.MultiImageComparison
import com.searchai.app.domain.model.UniqueElementGroup

/**
 * Deterministic multi-image comparison engine comparing real individual Gemma/OCR outputs
 * across all 12 Module 4 dimensions.
 *
 * Strict guarantees:
 * - Zero fabricated or invented observations.
 * - Image-specific character IDs (`Img1:C1`, `Img2:C1`) — never merges distinct characters.
 * - Visually similar characters are labeled "Potentially similar-looking characters" only;
 *   never asserts they are the same real person or identity without explicit context.
 * - Preserves original dialogue spelling and punctuation verbatim.
 */
object MultiImageComparisonEngine {

    fun buildCombinedReport(
        batchId: String,
        title: String,
        individualReports: List<IndividualBatchReport>,
        createdAtEpochMs: Long = System.currentTimeMillis(),
    ): CombinedBatchReport {
        val completed = individualReports.filter { it.status == BatchItemStatus.COMPLETED }
        val failed = individualReports.count { it.status == BatchItemStatus.FAILED }
        val cancelled = individualReports.count { it.status == BatchItemStatus.CANCELLED }

        val comparison = compareReports(individualReports)
        return CombinedBatchReport(
            batchId = batchId.ifBlank { "batch_$createdAtEpochMs" },
            title = title.ifBlank { "Multi-Image Comparison (${individualReports.size} images)" },
            createdAtEpochMs = createdAtEpochMs,
            totalImages = individualReports.size,
            completedImages = completed.size,
            failedImages = failed,
            cancelledImages = cancelled,
            individualReports = individualReports,
            comparison = comparison,
        )
    }

    fun compareReports(reports: List<IndividualBatchReport>): MultiImageComparison {
        val completed = reports.filter { it.status == BatchItemStatus.COMPLETED && it.structured != null }
        val uncertainties = mutableListOf<String>()
        val similarities = mutableListOf<String>()
        val differences = mutableListOf<String>()

        reports.filter { it.status != BatchItemStatus.COMPLETED }.forEach { item ->
            uncertainties.add(
                "Image ${item.imageIndex} (${item.imageName}) was ${item.status.label.lowercase()}: " +
                    (item.errorMessage ?: "no completed structured analysis."),
            )
        }

        if (completed.size < 2) {
            uncertainties.add(
                "At least 2 completed structured image analyses are required for cross-image comparison.",
            )
        }

        val aspectBreakdown = mutableListOf<ComparisonAspect>()

        if (completed.isNotEmpty()) {
            // 1. Main subjects
            compareSingleTextAspect(
                aspect = "Main Subjects",
                completed = completed,
                extractor = { it.mainSubject },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
            // 2. Objects (set overlap & unique)
            compareListAspect(
                aspect = "Objects",
                completed = completed,
                extractor = { it.objects },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
            // 3. Backgrounds
            compareSingleTextAspect(
                aspect = "Backgrounds",
                completed = completed,
                extractor = { it.scene.background },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
            // 4. Environments
            compareSingleTextAspect(
                aspect = "Environments",
                completed = completed,
                extractor = { it.scene.environment },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
            // 5. Colours
            compareListAspect(
                aspect = "Colours",
                completed = completed,
                extractor = { it.colours },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
            // 6. Lighting
            compareSingleTextAspect(
                aspect = "Lighting",
                completed = completed,
                extractor = { it.lighting },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
            // 7. Art styles
            compareSingleTextAspect(
                aspect = "Art Styles",
                completed = completed,
                extractor = { it.artStyle },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
            // 8. Composition
            compareSingleTextAspect(
                aspect = "Composition",
                completed = completed,
                extractor = { it.composition },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
            // 9. Visible clothing
            compareListAspect(
                aspect = "Visible Clothing",
                completed = completed,
                extractor = { s -> s.characters.flatMap { it.clothing } },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
            // 10. Character poses
            compareListAspect(
                aspect = "Character Poses",
                completed = completed,
                extractor = { s -> s.characters.mapNotNull { it.bodyPose.takeIf(String::isNotBlank) } },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
            // 11. Visible facial expressions
            compareListAspect(
                aspect = "Visible Facial Expressions",
                completed = completed,
                extractor = { s -> s.characters.mapNotNull { it.estimatedEmotion.takeIf(String::isNotBlank) } },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
            // 12. Extracted dialogues
            compareListAspect(
                aspect = "Extracted Dialogues",
                completed = completed,
                extractor = { s -> s.dialogues.map { it.text } },
                similarities = similarities,
                differences = differences,
                aspectBreakdown = aspectBreakdown,
            )
        }

        // Unique elements per image (objects + colours + main subject + dialogue)
        val uniqueElements = computeUniqueElements(completed)

        // Character comparison (image-specific IDs, conservative similarity labeling)
        val characterComparisons = compareCharacters(completed)

        // Dialogue comparison (all extracted verbatim lines across all images)
        val dialogueComparisons = buildDialogueComparison(reports)

        // Propagate any per-image uncertainties
        completed.forEach { report ->
            report.structured?.uncertainties?.forEach { note ->
                if (note.isNotBlank()) {
                    uncertainties.add("Image ${report.imageIndex}: $note")
                }
            }
        }

        return MultiImageComparison(
            similarities = similarities.distinct(),
            differences = differences.distinct(),
            uniqueElements = uniqueElements,
            characterComparison = characterComparisons,
            dialogueComparison = dialogueComparisons,
            uncertainties = uncertainties.distinct(),
            aspectBreakdown = aspectBreakdown,
        )
    }

    private fun compareSingleTextAspect(
        aspect: String,
        completed: List<IndividualBatchReport>,
        extractor: (StructuredImageAnalysis) -> String,
        similarities: MutableList<String>,
        differences: MutableList<String>,
        aspectBreakdown: MutableList<ComparisonAspect>,
    ) {
        val values = completed.associate { report ->
            "Image ${report.imageIndex}" to extractor(report.structured!!).trim()
        }
        val nonBlank = values.filterValues { it.isNotBlank() }
        if (nonBlank.isEmpty()) return

        val normalizedDistinct = nonBlank.values.map { normalize(it) }.distinct()
        val summary = when {
            nonBlank.size < 2 -> "Only reported for ${nonBlank.keys.first()}."
            normalizedDistinct.size == 1 -> {
                similarities.add("$aspect match across ${nonBlank.size} image(s): \"${nonBlank.values.first()}\".")
                "Similar across compared images."
            }
            else -> {
                differences.add(
                    "$aspect differ: " + nonBlank.entries.joinToString(" vs ") { "${it.key} (${it.value})" } + ".",
                )
                "Different across images."
            }
        }
        aspectBreakdown.add(ComparisonAspect(aspect = aspect, imageValues = nonBlank, summary = summary))
    }

    private fun compareListAspect(
        aspect: String,
        completed: List<IndividualBatchReport>,
        extractor: (StructuredImageAnalysis) -> List<String>,
        similarities: MutableList<String>,
        differences: MutableList<String>,
        aspectBreakdown: MutableList<ComparisonAspect>,
    ) {
        val rawLists = completed.associate { report ->
            report.imageIndex to extractor(report.structured!!).map { it.trim() }.filter { it.isNotBlank() }.distinct()
        }
        val nonEmpty = rawLists.filterValues { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return

        val imageValues = nonEmpty.entries.associate { (idx, list) ->
            "Image $idx" to list.joinToString(", ")
        }
        val summary = if (nonEmpty.size < 2) {
            "Only observed in Image ${nonEmpty.keys.first()}."
        } else {
            val normalizedSets = nonEmpty.values.map { list -> list.map(::normalize).toSet() }
            val common = normalizedSets.reduce { acc, next -> acc.intersect(next) }
            val allUnion = normalizedSets.reduce { acc, next -> acc.union(next) }
            val onlySome = allUnion - common

            if (common.isNotEmpty()) {
                similarities.add(
                    "Shared $aspect across images: ${common.take(8).joinToString(", ")}.",
                )
            }
            if (onlySome.isNotEmpty()) {
                differences.add(
                    "$aspect vary across images (${onlySome.size} non-shared item(s)).",
                )
            }
            when {
                common.isNotEmpty() && onlySome.isEmpty() -> "Identical observed set across images."
                common.isNotEmpty() -> "${common.size} shared, ${onlySome.size} differing item(s)."
                else -> "No direct overlap observed."
            }
        }
        aspectBreakdown.add(ComparisonAspect(aspect = aspect, imageValues = imageValues, summary = summary))
    }

    private fun computeUniqueElements(completed: List<IndividualBatchReport>): List<UniqueElementGroup> {
        if (completed.size < 2) return emptyList()
        val setsByImage = completed.associate { report ->
            val s = report.structured!!
            val items = (s.objects + s.colours + listOfNotNull(s.mainSubject.takeIf(String::isNotBlank)))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            report to items
        }

        return completed.map { current ->
            val currentItems = setsByImage[current].orEmpty()
            val otherNormalized = setsByImage
                .filterKeys { it.imageIndex != current.imageIndex }
                .values
                .flatten()
                .map(::normalize)
                .toSet()

            val unique = currentItems.filter { normalize(it) !in otherNormalized }.distinct()
            UniqueElementGroup(
                imageIndex = current.imageIndex,
                imageName = current.imageName,
                items = unique,
            )
        }
    }

    /**
     * Pairwise comparison across characters from DIFFERENT images using image-specific IDs.
     * Labels close matches cautiously as "Potentially similar-looking characters" — never asserts identity.
     */
    private fun compareCharacters(completed: List<IndividualBatchReport>): List<CharacterComparisonEntry> {
        val entries = mutableListOf<CharacterComparisonEntry>()
        for (i in 0 until completed.size) {
            for (j in i + 1 until completed.size) {
                val r1 = completed[i]
                val r2 = completed[j]
                val c1List = r1.structured?.characters.orEmpty()
                val c2List = r2.structured?.characters.orEmpty()

                for (c1 in c1List) {
                    for (c2 in c2List) {
                        val shared = mutableListOf<String>()
                        val diff = mutableListOf<String>()

                        val cloth1 = c1.clothing.map(::normalize).toSet()
                        val cloth2 = c2.clothing.map(::normalize).toSet()
                        val sharedCloth = cloth1.intersect(cloth2)
                        if (sharedCloth.isNotEmpty()) {
                            shared.add("Clothing: ${sharedCloth.joinToString(", ")}")
                        } else if (cloth1.isNotEmpty() || cloth2.isNotEmpty()) {
                            diff.add("Clothing: ${c1.clothing.joinToString("/").ifBlank { "—" }} vs ${c2.clothing.joinToString("/").ifBlank { "—" }}")
                        }

                        val acc1 = c1.accessories.map(::normalize).toSet()
                        val acc2 = c2.accessories.map(::normalize).toSet()
                        val sharedAcc = acc1.intersect(acc2)
                        if (sharedAcc.isNotEmpty()) {
                            shared.add("Accessories: ${sharedAcc.joinToString(", ")}")
                        } else if (acc1.isNotEmpty() || acc2.isNotEmpty()) {
                            diff.add("Accessories differ")
                        }

                        compareCharField("Hair", c1.hairAppearance, c2.hairAppearance, shared, diff)
                        compareCharField("Age group", c1.ageGroup, c2.ageGroup, shared, diff, ignoreValue = "unknown")
                        compareCharField("Pose", c1.bodyPose, c2.bodyPose, shared, diff)
                        compareCharField("Expression", c1.estimatedEmotion, c2.estimatedEmotion, shared, diff, ignoreValue = "unclear")
                        compareCharField("Position", c1.position, c2.position, shared, diff)

                        val looksSimilar = shared.count {
                            it.startsWith("Clothing:") || it.startsWith("Hair:") || it.startsWith("Accessories:")
                        } >= 2 || (shared.size >= 3)

                        entries.add(
                            CharacterComparisonEntry(
                                firstImageIndex = r1.imageIndex,
                                firstCharacterId = scopedCharacterId(r1.imageIndex, c1.characterId),
                                firstCharacterName = c1.name,
                                secondImageIndex = r2.imageIndex,
                                secondCharacterId = scopedCharacterId(r2.imageIndex, c2.characterId),
                                secondCharacterName = c2.name,
                                label = if (looksSimilar) {
                                    "Potentially similar-looking characters"
                                } else {
                                    "Distinct visible appearances"
                                },
                                sharedAttributes = shared,
                                differentAttributes = diff,
                                note = if (looksSimilar) {
                                    "Visual attributes overlap only — does NOT confirm the same person or character."
                                } else {
                                    "Compared on visible non-identifying attributes only."
                                },
                            ),
                        )
                    }
                }
            }
        }
        return entries
    }

    private fun compareCharField(
        label: String,
        v1: String,
        v2: String,
        shared: MutableList<String>,
        diff: MutableList<String>,
        ignoreValue: String? = null,
    ) {
        val n1 = normalize(v1)
        val n2 = normalize(v2)
        if (n1.isEmpty() && n2.isEmpty()) return
        if (ignoreValue != null && n1 == ignoreValue && n2 == ignoreValue) return
        if (n1.isNotEmpty() && n1 == n2) {
            shared.add("$label: $v1")
        } else {
            diff.add("$label: ${v1.ifBlank { "—" }} vs ${v2.ifBlank { "—" }}")
        }
    }

    private fun buildDialogueComparison(reports: List<IndividualBatchReport>): List<DialogueComparisonEntry> {
        val out = mutableListOf<DialogueComparisonEntry>()
        for (report in reports) {
            val dialogues = report.structured?.dialogues.orEmpty()
            for (d in dialogues) {
                out.add(
                    DialogueComparisonEntry(
                        imageIndex = report.imageIndex,
                        imageName = report.imageName,
                        dialogueId = d.dialogueId,
                        characterId = if (d.characterId.isNotBlank()) {
                            scopedCharacterId(report.imageIndex, d.characterId)
                        } else {
                            ""
                        },
                        characterName = d.characterName.ifBlank { CharacterAnalysis.UNKNOWN_CHARACTER_NAME },
                        originalText = d.text, // Verbatim spelling & punctuation preserved
                        language = d.language,
                        sourceType = d.sourceType,
                        confidence = d.confidence,
                        isUncertain = d.isUncertain,
                    ),
                )
            }
        }
        return out
    }

    /**
     * Produces a strict image-scoped character identifier (e.g. `Img1:C1`) so characters from
     * different images never collide or merge.
     */
    fun scopedCharacterId(imageIndex: Int, rawCharacterId: String): String {
        val clean = rawCharacterId.trim().ifBlank { "C?" }
        return if (clean.startsWith("Img", ignoreCase = true)) clean else "Img$imageIndex:$clean"
    }

    /**
     * Validates IDs, counts, and internal references of a combined batch report without modifying
     * original individual reports.
     */
    fun validateCombinedReport(report: CombinedBatchReport): List<String> {
        val issues = mutableListOf<String>()
        if (report.batchId.isBlank()) issues.add("Missing batch_id.")
        if (report.totalImages != report.individualReports.size) {
            issues.add("total_images (${report.totalImages}) does not match individual_reports size (${report.individualReports.size}).")
        }
        val expectedCompleted = report.individualReports.count { it.status == BatchItemStatus.COMPLETED }
        if (report.completedImages != expectedCompleted) {
            issues.add("completed_images (${report.completedImages}) does not match completed report count ($expectedCompleted).")
        }
        val expectedFailed = report.individualReports.count { it.status == BatchItemStatus.FAILED }
        if (report.failedImages != expectedFailed) {
            issues.add("failed_images (${report.failedImages}) does not match failed report count ($expectedFailed).")
        }
        val seenItemIds = mutableSetOf<String>()
        report.individualReports.forEach { ind ->
            if (!seenItemIds.add(ind.itemId)) {
                issues.add("Duplicate item_id detected: ${ind.itemId}")
            }
        }
        val validScopedIds = report.individualReports.flatMap { r ->
            r.structured?.characters.orEmpty().map { scopedCharacterId(r.imageIndex, it.characterId) }
        }.toSet()
        report.comparison.dialogueComparison.forEach { d ->
            if (d.characterId.isNotBlank() && d.characterId !in validScopedIds) {
                issues.add("Dialogue ${d.dialogueId} references unknown scoped character_id ${d.characterId}.")
            }
        }
        return issues
    }

    private fun normalize(value: String): String =
        value.trim().lowercase().replace(Regex("\\s+"), " ")
}
