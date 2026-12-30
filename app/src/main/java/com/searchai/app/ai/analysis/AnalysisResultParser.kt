package com.searchai.app.ai.analysis

import com.searchai.app.ai.engine.ExecutionBackend
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.roundToInt

/**
 * Result of Pass 1 general image understanding.
 */
data class GeneralPassResult(
    val imageDescription: String = "",
    val mainSubject: String = "",
    val secondarySubjects: List<String> = emptyList(),
    val colours: List<String> = emptyList(),
    val lighting: String = "",
    val cameraPerspective: String = "",
    val artStyle: String = "",
    val imageQuality: String = "",
    val composition: String = "",
    val uncertainties: List<String> = emptyList(),
)

/**
 * Result of Pass 2 object and scene understanding.
 */
data class ScenePassResult(
    val objects: List<String> = emptyList(),
    val foregroundObjects: List<String> = emptyList(),
    val backgroundObjects: List<String> = emptyList(),
    val actionsAndGestures: List<String> = emptyList(),
    val scene: StructuredSceneInfo = StructuredSceneInfo(),
    val uncertainties: List<String> = emptyList(),
)

/**
 * Result of Pass 4 dialogue & visible text extraction.
 */
data class DialoguePassResult(
    val visibleText: List<String> = emptyList(),
    val dialogues: List<DialogueEntry> = emptyList(),
    val uncertainties: List<String> = emptyList(),
)

/**
 * Dedicated parser, safe JSON recovery helper, and Pass 6 validator for Gemma 4 E2B responses.
 *
 * Guarantees:
 * - Never invents missing facts, names, or dialogue during parsing or recovery.
 * - Preserves original raw model text in [ParsedAiResponse.rawText].
 * - Enforces unique Character IDs and Dialogue IDs, removes duplicate entries, checks
 *   character-dialogue link consistency, clamps invalid confidence values to 0..100,
 *   and flags uncertainty clearly.
 */
object AnalysisResultParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        explicitNulls = false
    }

    fun parseFullAnalysis(
        rawText: String,
        backendUsed: ExecutionBackend,
        inferenceDurationMs: Long,
        visionInputVerified: Boolean,
        executionMode: AnalysisExecutionMode = AnalysisExecutionMode.REDUCED_SINGLE_PASS,
    ): ParsedAiResponse {
        val candidateJson = extractJsonObject(rawText)
        if (candidateJson == null) {
            return ParsedAiResponse(
                rawText = rawText,
                structured = null,
                isValidJson = false,
                parseError = "Response was returned as plain text rather than JSON.",
                backendUsed = backendUsed,
                inferenceDurationMs = inferenceDurationMs,
                visionInputVerified = visionInputVerified,
                executionMode = executionMode,
                validationReport = ValidationReport(
                    isRecovered = false,
                    warnings = listOf("No JSON object found in model output; raw text preserved."),
                ),
            )
        }

        val (root, recovered, clampedDuringParse) = parseJsonObjectWithRecovery(candidateJson)
        if (root == null) {
            return ParsedAiResponse(
                rawText = rawText,
                structured = null,
                isValidJson = false,
                parseError = "Invalid JSON response after safe recovery attempt. Raw output preserved.",
                backendUsed = backendUsed,
                inferenceDurationMs = inferenceDurationMs,
                visionInputVerified = visionInputVerified,
                executionMode = executionMode,
                validationReport = ValidationReport(
                    isRecovered = false,
                    warnings = listOf("Malformed JSON could not be recovered safely without inventing data."),
                ),
            )
        }

        val (rawStructured, parsedClampedCount) = parseStructuredObjectWithCount(root)
        val (validated, report) = validateAndNormalize(
            structured = rawStructured,
            wasRecovered = recovered,
            initialClampedCount = clampedDuringParse + parsedClampedCount,
        )

        return ParsedAiResponse(
            rawText = rawText,
            structured = validated,
            isValidJson = true,
            parseError = if (recovered) "JSON formatting was safely repaired (no data invented)." else null,
            backendUsed = backendUsed,
            inferenceDurationMs = inferenceDurationMs,
            visionInputVerified = visionInputVerified,
            executionMode = executionMode,
            validationReport = report,
        )
    }

    fun parseGeneralPass(rawText: String): Result<GeneralPassResult> {
        val candidate = extractJsonObject(rawText)
            ?: return Result.failure(IllegalArgumentException("No JSON payload found for Pass 1."))
        val (root, _, _) = parseJsonObjectWithRecovery(candidate)
        if (root == null) return Result.failure(IllegalArgumentException("Malformed JSON in Pass 1."))
        return Result.success(
            GeneralPassResult(
                imageDescription = root.stringField("image_description").orEmpty(),
                mainSubject = root.stringField("main_subject").orEmpty(),
                secondarySubjects = root.stringList("secondary_subjects").distinct(),
                colours = root.stringList("colours").distinct(),
                lighting = root.stringField("lighting").orEmpty(),
                cameraPerspective = root.stringField("camera_perspective").orEmpty(),
                artStyle = root.stringField("art_style").orEmpty(),
                imageQuality = root.stringField("image_quality").orEmpty(),
                composition = root.stringField("composition").orEmpty(),
                uncertainties = root.stringList("uncertainties").distinct(),
            ),
        )
    }

    fun parseScenePass(rawText: String): Result<ScenePassResult> {
        val candidate = extractJsonObject(rawText)
            ?: return Result.failure(IllegalArgumentException("No JSON payload found for Pass 2."))
        val (root, _, _) = parseJsonObjectWithRecovery(candidate)
        if (root == null) return Result.failure(IllegalArgumentException("Malformed JSON in Pass 2."))
        val sceneObj = root["scene"] as? JsonObject
        return Result.success(
            ScenePassResult(
                objects = root.stringList("objects").distinct(),
                foregroundObjects = root.stringList("foreground_objects").distinct(),
                backgroundObjects = root.stringList("background_objects").distinct(),
                actionsAndGestures = root.stringList("actions_and_gestures").distinct(),
                scene = StructuredSceneInfo(
                    environment = sceneObj?.stringField("environment").orEmpty(),
                    foreground = sceneObj?.stringField("foreground").orEmpty(),
                    background = sceneObj?.stringField("background").orEmpty(),
                ),
                uncertainties = root.stringList("uncertainties").distinct(),
            ),
        )
    }

    fun parseCharacters(rawText: String): Result<List<CharacterAnalysis>> {
        val candidate = extractJsonObject(rawText) ?: extractJsonArray(rawText)
            ?: return Result.failure(IllegalArgumentException("No JSON characters payload found."))
        return try {
            val repaired = repairCommonJsonIssues(candidate)
            val element = json.parseToJsonElement(repaired)
            val array = when (element) {
                is JsonArray -> element
                is JsonObject -> element["characters"] as? JsonArray ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
            val parsed = array.mapIndexedNotNull { idx, item -> parseCharacter(item, idx).first }
            Result.success(deduplicateAndNormalizeCharacters(parsed).first)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseDialoguePass(rawText: String): Result<DialoguePassResult> {
        val candidate = extractJsonObject(rawText) ?: extractJsonArray(rawText)
            ?: return Result.failure(IllegalArgumentException("No JSON dialogues payload found."))
        return try {
            val repaired = repairCommonJsonIssues(candidate)
            val element = json.parseToJsonElement(repaired)
            val visibleText = if (element is JsonObject) element.stringList("visible_text").distinct() else emptyList()
            val uncertainties = if (element is JsonObject) element.stringList("uncertainties").distinct() else emptyList()
            val array = when (element) {
                is JsonArray -> element
                is JsonObject -> element["dialogues"] as? JsonArray ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
            val dialogues = array.mapIndexedNotNull { idx, item -> parseDialogue(item, idx).first }
            Result.success(
                DialoguePassResult(
                    visibleText = visibleText,
                    dialogues = dialogues,
                    uncertainties = uncertainties,
                ),
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseDialogues(rawText: String): Result<List<DialogueEntry>> =
        parseDialoguePass(rawText).map { it.dialogues }

    fun parseEmotions(rawText: String): Result<List<EmotionEstimate>> {
        val candidate = extractJsonObject(rawText) ?: extractJsonArray(rawText)
            ?: return Result.failure(IllegalArgumentException("No JSON emotions payload found."))
        return try {
            val repaired = repairCommonJsonIssues(candidate)
            val element = json.parseToJsonElement(repaired)
            val array = when (element) {
                is JsonArray -> element
                is JsonObject -> element["emotions"] as? JsonArray
                    ?: element["characters"] as? JsonArray
                    ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
            val parsed = array.mapIndexedNotNull { idx, item ->
                val obj = item as? JsonObject ?: return@mapIndexedNotNull null
                val rawLabel = obj.stringField("emotion")
                    ?: obj.stringField("estimated_emotion")
                    ?: obj.stringField("label")
                val expressionDesc = obj.stringField("expression_description")
                    ?: obj.stringField("facial_expression")
                    ?: ""
                val evidence = obj.stringField("visual_evidence")
                    ?: obj.stringField("emotion_evidence")
                    ?: ""
                val (rawConf, _) = obj.confidenceFieldWithFlag("confidence")
                    ?: obj.confidenceFieldWithFlag("emotion_confidence")
                    ?: (0 to false)
                val label = EmotionLabel.fromRaw(rawLabel)
                val notes = obj.stringList("uncertainty_notes").toMutableList()
                if (label == EmotionLabel.UNCLEAR && notes.isEmpty()) {
                    notes.add("Expression could not be reliably determined from visible evidence.")
                }
                EmotionEstimate(
                    characterId = obj.stringField("character_id").orEmpty().trim().ifBlank { "C${idx + 1}" },
                    expressionDescription = expressionDesc,
                    label = label,
                    confidence = if (label == EmotionLabel.UNCLEAR && rawConf == 0) 0 else rawConf.coerceIn(0, 100),
                    visualEvidence = evidence,
                    uncertaintyNotes = notes.distinct(),
                )
            }
            Result.success(parsed)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * PASS 6: Deterministic structural validator, deduplicator, and cross-reference checker (Module 8).
     * Never fabricates missing facts, names, or dialogue.
     */
    fun validateAndNormalize(
        structured: StructuredImageAnalysis,
        wasRecovered: Boolean = false,
        initialClampedCount: Int = 0,
        extraWarnings: List<String> = emptyList(),
    ): Pair<StructuredImageAnalysis, ValidationReport> {
        val warnings = extraWarnings.toMutableList()
        if (wasRecovered) {
            warnings.add("JSON syntax required safe recovery; verify extracted fields.")
        }

        // 1. Validate & deduplicate characters with guaranteed unique IDs
        val (cleanChars, dupCharsRemoved, charConfClamped) =
            deduplicateAndNormalizeCharacters(structured.characters)

        val validCharMap = cleanChars.associateBy { it.characterId }

        // 2. Validate & deduplicate dialogues + check character-dialogue link consistency
        val seenDialogueIds = mutableSetOf<String>()
        val seenDialogueKeys = mutableSetOf<String>()
        var dupDialoguesRemoved = 0
        var orphanedRefsReset = 0
        var dlgConfClamped = 0
        val cleanDialogues = mutableListOf<DialogueEntry>()

        for ((idx, entry) in structured.dialogues.withIndex()) {
            val trimmedText = entry.text
            if (trimmedText.isBlank()) continue

            val dedupKey = "${entry.characterId.lowercase()}|${trimmedText.trim().lowercase().replace(Regex("\\s+"), " ")}"
            if (!seenDialogueKeys.add(dedupKey)) {
                dupDialoguesRemoved++
                continue
            }

            var cid = entry.characterId.trim()
            var cname = entry.characterName.trim()

            // Enforce character-dialogue link consistency.
            if (cid.isNotBlank()) {
                val matched = validCharMap[cid]
                if (matched != null) {
                    if (cname.isBlank() || cname.equals(CharacterAnalysis.UNKNOWN_CHARACTER_NAME, ignoreCase = true)) {
                        cname = matched.name
                    }
                } else {
                    orphanedRefsReset++
                    warnings.add("Dialogue ${entry.dialogueId.ifBlank { "D${idx + 1}" }} referenced missing character ID \"$cid\"; reset to Unknown Character.")
                    cid = ""
                    cname = CharacterAnalysis.UNKNOWN_CHARACTER_NAME
                }
            } else if (cname.isBlank()) {
                cname = CharacterAnalysis.UNKNOWN_CHARACTER_NAME
            }

            val rawConf = entry.confidence
            val clampedConf = rawConf.coerceIn(0, 100)
            if (clampedConf != rawConf) dlgConfClamped++

            val uniqueId = ensureUniqueId(
                preferred = entry.dialogueId.trim().ifBlank { "D${idx + 1}" },
                prefix = "D",
                used = seenDialogueIds,
            )

            val uncertain = entry.isUncertain ||
                clampedConf in 1..49 ||
                trimmedText.contains("[unclear]", ignoreCase = true) ||
                (cid.isBlank() && entry.sourceType.equals(DialogueSourceType.SPEECH_BUBBLE.displayName, ignoreCase = true))

            cleanDialogues.add(
                entry.copy(
                    dialogueId = uniqueId,
                    characterId = cid,
                    characterName = cname,
                    text = trimmedText,
                    confidence = clampedConf,
                    isUncertain = uncertain,
                    sourceType = DialogueSourceType.fromRaw(entry.sourceType).displayName,
                ),
            )
        }

        // 3. Report missing core fields as warnings without inventing data
        if (structured.imageDescription.isBlank() && structured.mainSubject.isBlank()) {
            warnings.add("General image description and main subject were empty in model output.")
        }
        if (dupCharsRemoved > 0) {
            warnings.add("Removed $dupCharsRemoved duplicate character record(s).")
        }
        if (dupDialoguesRemoved > 0) {
            warnings.add("Removed $dupDialoguesRemoved duplicate dialogue entry(ies).")
        }

        val totalClamped = initialClampedCount + charConfClamped + dlgConfClamped
        if (totalClamped > 0) {
            warnings.add("Clamped $totalClamped out-of-range confidence value(s) to 0..100.")
        }

        val mergedUncertainties = (structured.uncertainties + structured.confidenceNotes)
            .filter { it.isNotBlank() }
            .distinct()

        val report = ValidationReport(
            isRecovered = wasRecovered,
            duplicateCharactersRemoved = dupCharsRemoved,
            duplicateDialoguesRemoved = dupDialoguesRemoved,
            orphanedDialogueRefsReset = orphanedRefsReset,
            invalidConfidencesClamped = totalClamped,
            warnings = warnings.distinct(),
        )

        val normalized = structured.copy(
            status = structured.status.ifBlank { "success" },
            secondarySubjects = structured.secondarySubjects.filter { it.isNotBlank() }.distinct(),
            objects = structured.objects.filter { it.isNotBlank() }.distinct(),
            foregroundObjects = structured.foregroundObjects.filter { it.isNotBlank() }.distinct(),
            backgroundObjects = structured.backgroundObjects.filter { it.isNotBlank() }.distinct(),
            actionsAndGestures = structured.actionsAndGestures.filter { it.isNotBlank() }.distinct(),
            colours = structured.colours.filter { it.isNotBlank() }.distinct(),
            visibleText = structured.visibleText.filter { it.isNotBlank() }.distinct(),
            characters = cleanChars,
            characterCount = cleanChars.size,
            dialogues = cleanDialogues,
            uncertainties = mergedUncertainties,
            validationReport = report,
        )

        return normalized to report
    }

    private fun deduplicateAndNormalizeCharacters(
        rawCharacters: List<CharacterAnalysis>,
    ): Triple<List<CharacterAnalysis>, Int, Int> {
        val usedIds = mutableSetOf<String>()
        val seenSignatures = mutableSetOf<String>()
        var duplicatesRemoved = 0
        var confClamped = 0
        val out = mutableListOf<CharacterAnalysis>()

        for ((idx, ch) in rawCharacters.withIndex()) {
            val name = ch.name.trim().ifBlank { CharacterAnalysis.UNKNOWN_CHARACTER_NAME }
            val age = ch.ageGroup.trim().ifBlank { CharacterAnalysis.UNKNOWN_AGE_GROUP }
            val pos = ch.position.trim().lowercase()
            val hair = ch.hairAppearance.trim().lowercase()
            val clothingKey = ch.clothing.map { it.trim().lowercase() }.sorted().joinToString(",")

            // Duplicate check: only treat as duplicate if position + core appearance match identically.
            val signature = if (pos.isNotBlank() && (hair.isNotBlank() || clothingKey.isNotBlank() || name != CharacterAnalysis.UNKNOWN_CHARACTER_NAME)) {
                "${name.lowercase()}|$pos|$hair|$clothingKey"
            } else {
                ""
            }
            if (signature.isNotEmpty() && !seenSignatures.add(signature)) {
                duplicatesRemoved++
                continue
            }

            val emotionEnum = EmotionLabel.fromRaw(ch.estimatedEmotion)
            val clampedConf = ch.emotionConfidence.coerceIn(0, 100)
            if (clampedConf != ch.emotionConfidence) confClamped++

            val notes = ch.uncertaintyNotes.filter { it.isNotBlank() }.toMutableList()
            if (emotionEnum == EmotionLabel.UNCLEAR && notes.none { it.contains("expression", ignoreCase = true) || it.contains("unclear", ignoreCase = true) }) {
                notes.add("Facial expression marked Unclear based on available visible evidence.")
            }

            val uniqueId = ensureUniqueId(
                preferred = ch.characterId.trim().ifBlank { "C${idx + 1}" },
                prefix = "C",
                used = usedIds,
            )

            out.add(
                ch.copy(
                    characterId = uniqueId,
                    name = name,
                    ageGroup = age,
                    clothing = ch.clothing.filter { it.isNotBlank() }.distinct(),
                    accessories = ch.accessories.filter { it.isNotBlank() }.distinct(),
                    estimatedEmotion = emotionEnum.displayName,
                    emotionConfidence = clampedConf,
                    uncertaintyNotes = notes.distinct(),
                ),
            )
        }
        return Triple(out, duplicatesRemoved, confClamped)
    }

    private fun ensureUniqueId(preferred: String, prefix: String, used: MutableSet<String>): String {
        if (used.add(preferred)) return preferred
        var counter = 1
        while (true) {
            val candidate = "$prefix$counter"
            if (used.add(candidate)) return candidate
            counter++
        }
    }

    private fun parseStructuredObjectWithCount(root: JsonObject): Pair<StructuredImageAnalysis, Int> {
        val sceneObj = root["scene"] as? JsonObject
        val scene = StructuredSceneInfo(
            environment = sceneObj?.stringField("environment").orEmpty(),
            foreground = sceneObj?.stringField("foreground").orEmpty(),
            background = sceneObj?.stringField("background").orEmpty(),
        )

        var clampedCount = 0
        val characters = (root["characters"] as? JsonArray)
            ?.mapIndexedNotNull { idx, item ->
                val (ch, clamped) = parseCharacter(item, idx)
                if (clamped) clampedCount++
                ch
            }
            .orEmpty()

        val dialogues = (root["dialogues"] as? JsonArray)
            ?.mapIndexedNotNull { idx, item ->
                val (dlg, clamped) = parseDialogue(item, idx)
                if (clamped) clampedCount++
                dlg
            }
            .orEmpty()

        val confidenceNotes = root.stringList("confidence_notes")
        val uncertainties = (root.stringList("uncertainties") + confidenceNotes).distinct()

        val reportedCharCount = root["character_count"]
            ?.let { it as? JsonPrimitive }
            ?.intOrNull
            ?: characters.size

        return StructuredImageAnalysis(
            status = root.stringField("status").orEmpty().ifBlank { "success" },
            imageDescription = root.stringField("image_description").orEmpty(),
            mainSubject = root.stringField("main_subject").orEmpty(),
            secondarySubjects = root.stringList("secondary_subjects"),
            objects = root.stringList("objects"),
            foregroundObjects = root.stringList("foreground_objects"),
            backgroundObjects = root.stringList("background_objects"),
            actionsAndGestures = root.stringList("actions_and_gestures"),
            characterCount = reportedCharCount.coerceAtLeast(characters.size),
            scene = scene,
            characters = characters,
            dialogues = dialogues,
            colours = root.stringList("colours"),
            lighting = root.stringField("lighting").orEmpty(),
            cameraPerspective = root.stringField("camera_perspective").orEmpty(),
            artStyle = root.stringField("art_style").orEmpty(),
            visibleText = root.stringList("visible_text"),
            imageQuality = root.stringField("image_quality").orEmpty(),
            composition = root.stringField("composition").orEmpty(),
            uncertainties = uncertainties,
            confidenceNotes = confidenceNotes,
        ) to clampedCount
    }

    private fun parseCharacter(element: JsonElement, index: Int): Pair<CharacterAnalysis?, Boolean> {
        val obj = element as? JsonObject ?: return null to false
        val normalizedId = obj.stringField("character_id").orEmpty().trim().ifBlank { "C${index + 1}" }
        val normalizedName = obj.stringField("name").orEmpty().trim()
            .ifBlank { CharacterAnalysis.UNKNOWN_CHARACTER_NAME }
        val normalizedAge = obj.stringField("age_group").orEmpty().trim()
            .ifBlank { CharacterAnalysis.UNKNOWN_AGE_GROUP }
        val emotionLabel = EmotionLabel.fromRaw(obj.stringField("estimated_emotion"))
        val (confidence, wasClamped) = obj.confidenceFieldWithFlag("emotion_confidence") ?: (0 to false)

        return CharacterAnalysis(
            characterId = normalizedId,
            name = normalizedName,
            ageGroup = normalizedAge,
            clothing = obj.stringList("clothing"),
            accessories = obj.stringList("accessories"),
            hairAppearance = obj.stringField("hair_appearance").orEmpty(),
            facialExpression = obj.stringField("facial_expression").orEmpty(),
            estimatedEmotion = emotionLabel.displayName,
            emotionConfidence = confidence,
            emotionEvidence = obj.stringField("emotion_evidence").orEmpty(),
            bodyPose = obj.stringField("body_pose").orEmpty(),
            headDirection = obj.stringField("head_direction").orEmpty(),
            gestures = obj.stringField("gestures").orEmpty(),
            position = obj.stringField("position").orEmpty(),
            uncertaintyNotes = obj.stringList("uncertainty_notes"),
        ) to wasClamped
    }

    private fun parseDialogue(element: JsonElement, index: Int): Pair<DialogueEntry?, Boolean> {
        val obj = element as? JsonObject ?: return null to false
        val text = obj.stringField("text").orEmpty()
        if (text.isBlank()) return null to false

        val sourceType = DialogueSourceType.fromRaw(obj.stringField("source_type"))
        val (confidence, wasClamped) = obj.confidenceFieldWithFlag("confidence") ?: (0 to false)
        val explicitUncertain = (obj["is_uncertain"] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull() ?: false
        val uncertain = explicitUncertain || confidence in 1..49 || text.contains("[unclear]", ignoreCase = true)

        return DialogueEntry(
            dialogueId = obj.stringField("dialogue_id").orEmpty().trim().ifBlank { "D${index + 1}" },
            characterId = obj.stringField("character_id").orEmpty().trim(),
            characterName = obj.stringField("character_name").orEmpty().trim()
                .ifBlank { CharacterAnalysis.UNKNOWN_CHARACTER_NAME },
            text = text,
            language = obj.stringField("language").orEmpty(),
            sourceType = sourceType.displayName,
            confidence = confidence,
            isUncertain = uncertain,
            associationEvidence = obj.stringField("association_evidence").orEmpty(),
        ) to wasClamped
    }

    private fun parseJsonObjectWithRecovery(candidateJson: String): Triple<JsonObject?, Boolean, Int> {
        try {
            return Triple(json.parseToJsonElement(candidateJson).jsonObject, false, 0)
        } catch (_: Exception) {
            // Attempt strictly safe structural repair without fabricating missing values.
        }
        val repaired = repairCommonJsonIssues(candidateJson)
        return try {
            val obj = json.parseToJsonElement(repaired).jsonObject
            Triple(obj, true, 0)
        } catch (_: Exception) {
            Triple(null, false, 0)
        }
    }

    /**
     * Repairs strictly syntactic LLM JSON slips (trailing commas before `}`/`]`).
     * Never invents missing fields or text.
     */
    fun repairCommonJsonIssues(raw: String): String {
        return raw.trim()
            .replace(Regex(",\\s*([}\\]])"), "$1")
    }

    /**
     * Extracts a JSON object from raw JSON, fenced Markdown block, or unclosed fence.
     */
    fun extractJsonObject(rawText: String): String? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null

        val fenceRegex = Regex("```(?:json)?\\s*(\\{[\\s\\S]*?\\})\\s*```", RegexOption.IGNORE_CASE)
        fenceRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it.trim() }

        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        if (firstBrace >= 0 && lastBrace > firstBrace) {
            return trimmed.substring(firstBrace, lastBrace + 1).trim()
        }
        return null
    }

    private fun extractJsonArray(rawText: String): String? {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return null

        val fenceRegex = Regex("```(?:json)?\\s*(\\[[\\s\\S]*?\\])\\s*```", RegexOption.IGNORE_CASE)
        fenceRegex.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it.trim() }

        val first = trimmed.indexOf('[')
        val last = trimmed.lastIndexOf(']')
        if (first >= 0 && last > first) {
            return trimmed.substring(first, last + 1).trim()
        }
        return null
    }

    private fun JsonObject.stringField(key: String): String? {
        val element = this[key] ?: return null
        if (element is JsonPrimitive) {
            return if (element.isString) element.content else element.contentOrNull?.takeUnless { it == "null" }
        }
        return null
    }

    private fun JsonObject.stringList(key: String): List<String> {
        val arr = this[key] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { item ->
            (item as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() && it != "null" }
        }
    }

    private fun JsonObject.confidenceFieldWithFlag(key: String): Pair<Int, Boolean>? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        val asDouble = primitive.doubleOrNull ?: return null
        if (!asDouble.isFinite()) return 0 to true
        val normalized = if (asDouble in 0.0..1.0 && asDouble > 0.0) {
            (asDouble * 100.0).roundToInt()
        } else {
            asDouble.roundToInt()
        }
        val clamped = normalized.coerceIn(0, 100)
        return clamped to (clamped != normalized)
    }
}

