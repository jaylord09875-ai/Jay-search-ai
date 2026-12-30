package com.searchai.app

import com.searchai.app.ai.analysis.AnalysisResultParser
import com.searchai.app.ai.analysis.CharacterAnalysis
import com.searchai.app.ai.analysis.DialogueSourceType
import com.searchai.app.ai.analysis.EmotionLabel
import com.searchai.app.ai.analysis.OCRAnalysisEngine
import com.searchai.app.ai.analysis.OcrAnalysisOutput
import com.searchai.app.ai.analysis.OcrTextBlock
import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.utils.AnalysisFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedAnalysisStep5Test {
    @Test
    fun parser_parsesFullStep5SchemaWithMultipleCharactersAndDialogues() {
        val raw = """
            ```json
            {
              "status": "success",
              "image_description": "Two illustrated characters stand on a street at dusk.",
              "main_subject": "Two illustrated characters",
              "objects": ["streetlight", "backpack"],
              "foreground_objects": ["backpack"],
              "background_objects": ["streetlight"],
              "character_count": 2,
              "scene": {
                "environment": "outdoor street",
                "foreground": "pavement",
                "background": "buildings"
              },
              "characters": [
                {
                  "character_id": "C1",
                  "name": "",
                  "age_group": "",
                  "clothing": ["blue jacket"],
                  "accessories": ["backpack"],
                  "hair_appearance": "short dark hair",
                  "facial_expression": "slight smile",
                  "estimated_emotion": "Happy",
                  "emotion_confidence": 0.78,
                  "emotion_evidence": "raised mouth corners",
                  "body_pose": "standing",
                  "head_direction": "right",
                  "gestures": "waving",
                  "position": "left"
                },
                {
                  "character_id": "C2",
                  "name": "Maya",
                  "age_group": "Young adult",
                  "clothing": ["coat"],
                  "accessories": [],
                  "facial_expression": "obscured",
                  "estimated_emotion": "unknown_mood",
                  "emotion_confidence": 120,
                  "body_pose": "walking",
                  "position": "right"
                }
              ],
              "dialogues": [
                {
                  "dialogue_id": "D1",
                  "character_id": "C1",
                  "character_name": "Unknown Character",
                  "text": "Wait up!",
                  "language": "English",
                  "source_type": "speech bubble",
                  "confidence": 0.91
                },
                {
                  "dialogue_id": "D2",
                  "character_id": "C2",
                  "character_name": "Maya",
                  "text": "Almost [unclear]",
                  "language": "English",
                  "source_type": "caption",
                  "confidence": 40
                }
              ],
              "colours": ["navy", "amber"],
              "lighting": "warm evening light",
              "camera_perspective": "eye level",
              "art_style": "Anime",
              "visible_text": ["Wait up!"],
              "image_quality": "sharp",
              "composition": "rule of thirds",
              "uncertainties": ["Second face is partially turned away."]
            }
            ```
        """.trimIndent()

        val parsed = AnalysisResultParser.parseFullAnalysis(
            rawText = raw,
            backendUsed = ExecutionBackend.CPU,
            inferenceDurationMs = 1500L,
            visionInputVerified = true,
        )

        assertTrue(parsed.isValidJson)
        val s = parsed.structured
        assertNotNull(s)
        assertEquals(2, s!!.characters.size)
        assertEquals(2, s.characterCount)

        // Blank name & age group default safely to non-identifying placeholders
        assertEquals(CharacterAnalysis.UNKNOWN_CHARACTER_NAME, s.characters[0].name)
        assertEquals(CharacterAnalysis.UNKNOWN_AGE_GROUP, s.characters[0].ageGroup)
        assertEquals("Happy", s.characters[0].estimatedEmotion)
        assertEquals(78, s.characters[0].emotionConfidence)

        // Unrecognized emotion defaults to Unclear, confidence clamped to 100
        assertEquals(EmotionLabel.UNCLEAR.displayName, s.characters[1].estimatedEmotion)
        assertEquals(100, s.characters[1].emotionConfidence)

        // Dialogues parsed with proper source types & uncertainty detection
        assertEquals(2, s.dialogues.size)
        assertEquals(DialogueSourceType.SPEECH_BUBBLE.displayName, s.dialogues[0].sourceType)
        assertEquals(91, s.dialogues[0].confidence)
        assertFalse(s.dialogues[0].isUncertain)
        assertEquals(DialogueSourceType.CAPTION.displayName, s.dialogues[1].sourceType)
        assertTrue(s.dialogues[1].isUncertain)
    }

    @Test
    fun emotionAndDialogueParsers_handleSeparatePayloadsAndMalformedJson() {
        val emotions = AnalysisResultParser.parseEmotions(
            """{"emotions":[{"character_id":"C1","emotion":"Surprised","confidence":0.66,"visual_evidence":"wide eyes"}]}""",
        ).getOrThrow()
        assertEquals(1, emotions.size)
        assertEquals(EmotionLabel.SURPRISED, emotions[0].label)
        assertEquals(66, emotions[0].confidence)

        val bad = AnalysisResultParser.parseFullAnalysis(
            rawText = "{ broken json [",
            backendUsed = ExecutionBackend.CPU,
            inferenceDurationMs = 200L,
            visionInputVerified = true,
        )
        assertFalse(bad.isValidJson)
        assertNull(bad.structured)
        assertNotNull(bad.parseError)
    }

    @Test
    fun formatter_supportsCopyActionsAndNonDestructiveEdits() {
        val raw = """
            {"status":"success","image_description":"Test scene","characters":[{"character_id":"C1","name":"Unknown Character","age_group":"Unknown","estimated_emotion":"Neutral","emotion_confidence":55}],"dialogues":[{"dialogue_id":"D1","character_id":"C1","character_name":"Unknown Character","text":"Hello!","language":"English","source_type":"speech bubble","confidence":90}]}
        """.trimIndent()
        val parsed = AnalysisResultParser.parseFullAnalysis(raw, ExecutionBackend.CPU, 100L, true)
        val dialogue = parsed.structured!!.dialogues.first()
        val editedOverlay = mapOf("D1" to "Hello there!")

        // Original dialogue text remains untouched
        assertEquals("Hello!", dialogue.text)
        assertEquals("Unknown Character: \"Hello there!\"", AnalysisFormatter.formatSingleDialogue(dialogue, editedOverlay))
        assertTrue(AnalysisFormatter.formatAllDialogues(parsed.structured.dialogues, editedOverlay).contains("[edited]"))

        val ocr = OcrAnalysisOutput(
            rawText = "नमस्ते Hello!",
            blocks = listOf(OcrTextBlock("नमस्ते Hello!", "hi", "Devanagari")),
            detectedLanguages = listOf("hi", "en"),
            engineName = OCRAnalysisEngine.ENGINE_LABEL,
            durationMs = 45L,
        )
        val full = AnalysisFormatter.formatAllAnalysis(parsed, ocr, editedOverlay)
        assertTrue(full.contains("Test scene"))
        assertTrue(full.contains("Hello there!"))
        assertTrue(full.contains("Local OCR"))
        assertTrue(full.contains("नमस्ते Hello!"))
    }

    @Test
    fun ocrHelper_detectsDevanagariScriptCorrectly() {
        assertTrue(OCRAnalysisEngine.containsDevanagari("नमस्ते"))
        assertFalse(OCRAnalysisEngine.containsDevanagari("Hello World!"))
    }
}
