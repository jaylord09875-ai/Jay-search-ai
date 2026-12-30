package com.searchai.app

import com.searchai.app.ai.analysis.AnalysisExecutionMode
import com.searchai.app.ai.analysis.AnalysisResultParser
import com.searchai.app.ai.analysis.CharacterAnalysis
import com.searchai.app.ai.analysis.ConfidenceLevel
import com.searchai.app.ai.analysis.DialogueEntry
import com.searchai.app.ai.analysis.DialoguePassResult
import com.searchai.app.ai.analysis.EmotionEstimate
import com.searchai.app.ai.analysis.EmotionLabel
import com.searchai.app.ai.analysis.GeneralPassResult
import com.searchai.app.ai.analysis.MultiPassAnalysisCoordinator
import com.searchai.app.ai.analysis.OCRAnalysisEngine
import com.searchai.app.ai.analysis.OcrTextBlock
import com.searchai.app.ai.analysis.ScenePassResult
import com.searchai.app.ai.analysis.StructuredSceneInfo
import com.searchai.app.ai.compatibility.DeviceCompatibilityChecker
import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.utils.AnalysisFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 7 structural & quality verification fixtures (Module 10).
 *
 * NOTE: These are deterministic JVM fixture tests validating parsing, normalization,
 * deduplication, cross-reference checks, OCR ordering, memory gating, and formatting.
 * They do NOT measure real Gemma 4 E2B multimodal accuracy on a physical Android device.
 */
class AdvancedUnderstandingStep7Test {

    @Test
    fun fixture01_singleCharacterImage_validatesUniqueIdAndSecondarySubjects() {
        val raw = """
            {
              "status": "success",
              "image_description": "A solitary traveler on a misty bridge.",
              "main_subject": "Traveler",
              "secondary_subjects": ["Bridge railing", "Lantern"],
              "actions_and_gestures": ["Looking over the water"],
              "characters": [
                {
                  "character_id": "C1",
                  "name": "",
                  "age_group": "Young Adult",
                  "clothing": ["Raincoat"],
                  "estimated_emotion": "Neutral",
                  "emotion_confidence": 74,
                  "emotion_evidence": "Relaxed brow and closed mouth",
                  "position": "Center"
                }
              ],
              "dialogues": []
            }
        """.trimIndent()
        val parsed = AnalysisResultParser.parseFullAnalysis(raw, ExecutionBackend.CPU, 450L, true)
        assertTrue(parsed.isValidJson)
        val s = parsed.structured!!
        assertEquals(1, s.characterCount)
        assertEquals("Unknown Character", s.characters.first().name)
        assertEquals(listOf("Bridge railing", "Lantern"), s.secondarySubjects)
        assertEquals(listOf("Looking over the water"), s.actionsAndGestures)
        assertEquals(ConfidenceLevel.MEDIUM, ConfidenceLevel.fromScore(74))
    }

    @Test
    fun fixture02_multipleCharactersAndDuplicatePrevention_keepsDistinctAndRemovesExactDuplicate() {
        val raw = """
            {
              "status": "success",
              "image_description": "Two characters in a hallway.",
              "main_subject": "Conversation",
              "characters": [
                {"character_id": "C1", "name": "Ren", "position": "left", "hair_appearance": "short black", "clothing": ["jacket"]},
                {"character_id": "C1", "name": "Ren", "position": "left", "hair_appearance": "short black", "clothing": ["jacket"]},
                {"character_id": "C1", "name": "Unknown Character", "position": "right", "hair_appearance": "long brown", "clothing": ["scarf"]}
              ]
            }
        """.trimIndent()
        val parsed = AnalysisResultParser.parseFullAnalysis(raw, ExecutionBackend.CPU, 500L, true)
        val s = parsed.structured!!
        // Exact duplicate removed, distinct second character given unique ID.
        assertEquals(2, s.characters.size)
        assertEquals(2, s.characters.map { it.characterId }.distinct().size)
        assertEquals(1, parsed.validationReport!!.duplicateCharactersRemoved)
    }

    @Test
    fun fixture03_noVisibleCharacters_preservesEmptyListAndSkipsEmotionData() {
        val (merged, report) = MultiPassAnalysisCoordinator.mergeAndValidatePasses(
            general = GeneralPassResult(
                imageDescription = "Empty desert dunes under clear sky.",
                mainSubject = "Sand dunes",
            ),
            scene = ScenePassResult(
                objects = listOf("dunes", "shadows"),
                scene = StructuredSceneInfo(environment = "Outdoor desert"),
            ),
            characters = emptyList(),
            dialoguesPass = DialoguePassResult(),
            emotions = emptyList(),
        )
        assertEquals(0, merged.characterCount)
        assertTrue(merged.characters.isEmpty())
        assertEquals(0, report.orphanedDialogueRefsReset)
    }

    @Test
    fun fixture04_speechBubbleAndMissingCharacterDialogueAssociation_resetsOrphanedRef() {
        val raw = """
            {
              "status": "success",
              "image_description": "Comic panel with two bubbles.",
              "main_subject": "Panel",
              "characters": [
                {"character_id": "C1", "name": "Kai", "position": "left"}
              ],
              "dialogues": [
                {
                  "dialogue_id": "D1",
                  "character_id": "C1",
                  "character_name": "",
                  "text": "Watch out!",
                  "source_type": "speech bubble",
                  "confidence": 88,
                  "association_evidence": "Bubble tail points directly to Kai on left"
                },
                {
                  "dialogue_id": "D2",
                  "character_id": "C99",
                  "character_name": "Ghost",
                  "text": "Behind you...",
                  "source_type": "speech bubble",
                  "confidence": 62
                }
              ]
            }
        """.trimIndent()
        val parsed = AnalysisResultParser.parseFullAnalysis(raw, ExecutionBackend.CPU, 400L, true)
        val dialogues = parsed.structured!!.dialogues
        assertEquals(2, dialogues.size)
        // Valid link enriched with character name.
        assertEquals("C1", dialogues[0].characterId)
        assertEquals("Kai", dialogues[0].characterName)
        assertEquals("Bubble tail points directly to Kai on left", dialogues[0].associationEvidence)
        // Orphaned link safely reset to Unknown Character and marked uncertain.
        assertEquals("", dialogues[1].characterId)
        assertEquals("Unknown Character", dialogues[1].characterName)
        assertTrue(dialogues[1].isUncertain)
        assertEquals(1, parsed.validationReport!!.orphanedDialogueRefsReset)
    }

    @Test
    fun fixture05_multipleDialogues_deduplicatesAndPreservesOriginalPunctuation() {
        val raw = """
            {
              "status": "success",
              "main_subject": "Dialogues",
              "dialogues": [
                {"dialogue_id": "D1", "character_id": "", "text": "Wait... what?!", "source_type": "caption", "confidence": 85},
                {"dialogue_id": "D2", "character_id": "", "text": "Wait...   what?!", "source_type": "caption", "confidence": 80},
                {"dialogue_id": "D3", "character_id": "", "text": "Let's go!", "source_type": "subtitle", "confidence": 90}
              ]
            }
        """.trimIndent()
        val parsed = AnalysisResultParser.parseFullAnalysis(raw, ExecutionBackend.CPU, 200L, true)
        assertEquals(2, parsed.structured!!.dialogues.size)
        assertEquals("Wait... what?!", parsed.structured.dialogues[0].text)
        assertEquals(1, parsed.validationReport!!.duplicateDialoguesRemoved)
    }

    @Test
    fun fixture06_unclearTextAndReplacementChar_flaggedWithoutAlteringVerbatimText() {
        val noisy = "H\uFFFDllo, w@rld!!"
        val (isUncertain, reason) = OCRAnalysisEngine.detectTextUncertainty(noisy)
        assertTrue(isUncertain)
        assertNotNull(reason)

        val symbols = "@#$%&*^!~+"
        val (symUncertain, _) = OCRAnalysisEngine.detectTextUncertainty(symbols)
        assertTrue(symUncertain)

        val clean = "Hello, world!"
        val (cleanUncertain, _) = OCRAnalysisEngine.detectTextUncertainty(clean)
        assertFalse(cleanUncertain)
    }

    @Test
    fun fixture07_multilingualOcrOrderingAndDeduplication_keepsVerbatimDevanagariAndLatin() {
        assertEquals(listOf("Latin", "Devanagari"), OCRAnalysisEngine.SUPPORTED_SCRIPTS)
        assertTrue(OCRAnalysisEngine.containsDevanagari("नमस्ते"))
        assertFalse(OCRAnalysisEngine.containsDevanagari("Hello"))

        val blocks = listOf(
            OcrTextBlock(text = "Bottom line", language = "en", script = "Latin", sortTop = 200, sortLeft = 10),
            OcrTextBlock(text = "Top right", language = "en", script = "Latin", sortTop = 10, sortLeft = 300),
            OcrTextBlock(text = "नमस्ते!", language = "hi", script = "Devanagari", sortTop = 12, sortLeft = 20),
            OcrTextBlock(text = "Bottom   line", language = "en", script = "Latin", sortTop = 202, sortLeft = 12),
        )
        val (deduped, removed) = OCRAnalysisEngine.deduplicateBlocks(blocks)
        assertEquals(1, removed)
        val ordered = OCRAnalysisEngine.sortBlocksInReadingOrder(deduped)
        assertEquals(listOf("नमस्ते!", "Top right", "Bottom line"), ordered.map { it.text })
    }

    @Test
    fun fixture08_09_smallFaceAndObscuredCharacter_defaultsToUnclearWithUncertaintyNotes() {
        val raw = """
            {
              "emotions": [
                {"character_id": "C1", "emotion": "mysterious", "confidence": 0, "visual_evidence": "Face obscured by shadow"}
              ]
            }
        """.trimIndent()
        val parsed = AnalysisResultParser.parseEmotions(raw).getOrThrow()
        assertEquals(EmotionLabel.UNCLEAR, parsed.first().label)
        assertTrue(parsed.first().uncertaintyNotes.isNotEmpty())
    }

    @Test
    fun fixture10_complexBackgroundAndConfidenceClamping_reportsClampedCount() {
        val raw = """
            {
              "status": "success",
              "main_subject": "Busy market",
              "scene": {
                "environment": "Crowded outdoor street market",
                "foreground": "Fruit stall",
                "background": "Layered signage and distant pedestrians"
              },
              "characters": [
                {"character_id": "C1", "estimated_emotion": "happy", "emotion_confidence": 145}
              ],
              "dialogues": [
                {"dialogue_id": "D1", "text": "Fresh mangoes!", "confidence": -12, "source_type": "other text"}
              ]
            }
        """.trimIndent()
        val parsed = AnalysisResultParser.parseFullAnalysis(raw, ExecutionBackend.CPU, 350L, true)
        assertEquals(100, parsed.structured!!.characters.first().emotionConfidence)
        assertEquals(0, parsed.structured.dialogues.first().confidence)
        assertEquals(2, parsed.validationReport!!.invalidConfidencesClamped)
    }

    @Test
    fun fixture11_malformedJson_repairsTrailingCommaOrPreservesRawTextWithoutInventing() {
        val trailingComma = """
            ```json
            {
              "status": "success",
              "main_subject": "Cat",
              "objects": ["cat", "sofa",],
            }
            ```
        """.trimIndent()
        val repaired = AnalysisResultParser.parseFullAnalysis(trailingComma, ExecutionBackend.CPU, 120L, true)
        assertTrue(repaired.isValidJson)
        assertTrue(repaired.validationReport!!.isRecovered)
        assertEquals("Cat", repaired.structured!!.mainSubject)
        assertEquals(listOf("cat", "sofa"), repaired.structured.objects)

        val broken = """{"status": "success", "main_subject": "Truncated..."""
        val unrecoverable = AnalysisResultParser.parseFullAnalysis(broken, ExecutionBackend.CPU, 120L, true)
        assertFalse(unrecoverable.isValidJson)
        assertEquals(broken, unrecoverable.rawText)
        assertTrue(unrecoverable.validationReport!!.warnings.isNotEmpty())
    }

    @Test
    fun fixture12_multiPassMerge_combinesAllPassesAndAnchorsEmotionsToCharacters() {
        val (merged, report) = MultiPassAnalysisCoordinator.mergeAndValidatePasses(
            general = GeneralPassResult(
                imageDescription = "Two travelers on a station platform.",
                mainSubject = "Train platform",
                secondarySubjects = listOf("Train car"),
                artStyle = "Anime",
            ),
            scene = ScenePassResult(
                objects = listOf("bench", "luggage"),
                actionsAndGestures = listOf("waving"),
                scene = StructuredSceneInfo(environment = "Outdoor station"),
            ),
            characters = listOf(
                CharacterAnalysis(characterId = "C1", name = "Unknown Character", position = "left"),
            ),
            dialoguesPass = DialoguePassResult(
                visibleText = listOf("Platform 2"),
                dialogues = listOf(
                    DialogueEntry(
                        dialogueId = "D1",
                        characterId = "C1",
                        characterName = "Unknown Character",
                        text = "Train's here!",
                        associationEvidence = "Tail points to C1",
                        confidence = 82,
                    ),
                ),
            ),
            emotions = listOf(
                EmotionEstimate(
                    characterId = "C1",
                    expressionDescription = "Open smile",
                    label = EmotionLabel.HAPPY,
                    confidence = 78,
                    visualEvidence = "Raised cheeks and open mouth",
                ),
            ),
        )
        assertEquals("Train platform", merged.mainSubject)
        assertEquals(listOf("Train car"), merged.secondarySubjects)
        assertEquals(listOf("waving"), merged.actionsAndGestures)
        assertEquals("Happy", merged.characters.first().estimatedEmotion)
        assertEquals("Open smile", merged.characters.first().facialExpression)
        assertEquals(0, report.orphanedDialogueRefsReset)

        val formatted = AnalysisFormatter.formatAllAnalysis(
            AnalysisResultParser.parseFullAnalysis(
                """{"main_subject":"S","secondary_subjects":["B"],"actions_and_gestures":["waving"],"dialogues":[{"dialogue_id":"D1","text":"Hi!","association_evidence":"tail links C1"}]}""",
                ExecutionBackend.CPU,
                100L,
                true,
                AnalysisExecutionMode.FULL_MULTI_PASS,
            ),
            ocrOutput = null,
        )
        assertTrue(formatted.contains("Secondary Subjects: B"))
        assertTrue(formatted.contains("Actions & Gestures: waving"))
        assertTrue(formatted.contains("Association: tail links C1"))
    }

    @Test
    fun fixture13_14_15_sixGbPhoneMemoryGating_recommendsMultiPassOnlyWithSufficientFreeRam() {
        val sixGb = 6L * 1024L * 1024L * 1024L
        val plentyFree = 2500L * 1024L * 1024L
        val tightFree = 1200L * 1024L * 1024L

        val healthyReport = DeviceCompatibilityChecker.buildReport(
            totalRamBytes = sixGb,
            availableRamBytes = plentyFree,
            availableStorageBytes = 40L * 1024L * 1024L * 1024L,
            isLowRamDevice = false,
            supportedAbis = listOf("arm64-v8a"),
            hasOpenClLibrary = false,
        )
        assertTrue(healthyReport.supportsMultiPass)
        assertEquals(1024, healthyReport.maxRecommendedImageDimension)

        val tightReport = DeviceCompatibilityChecker.buildReport(
            totalRamBytes = sixGb,
            availableRamBytes = tightFree,
            availableStorageBytes = 40L * 1024L * 1024L * 1024L,
            isLowRamDevice = false,
            supportedAbis = listOf("arm64-v8a"),
            hasOpenClLibrary = false,
        )
        assertFalse(tightReport.supportsMultiPass)
        assertEquals(768, tightReport.maxRecommendedImageDimension)

        assertEquals(6, MultiPassAnalysisCoordinator.defaultPassPlan().size)
    }
}
