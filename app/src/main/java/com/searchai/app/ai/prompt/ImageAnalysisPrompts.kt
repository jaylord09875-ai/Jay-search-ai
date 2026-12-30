package com.searchai.app.ai.prompt

/**
 * Reusable prompt identifiers across Search AI analysis modules.
 */
enum class AnalysisPromptId {
    GENERAL_IMAGE_UNDERSTANDING,
    OBJECT_ANALYSIS,
    CHARACTER_DESCRIPTION,
    EMOTION_ANALYSIS,
    DIALOGUE_EXTRACTION,
    SCENE_ANALYSIS,
    COLOUR_ANALYSIS,
    LIGHTING_ANALYSIS,
    ART_STYLE_ANALYSIS,
    VISIBLE_TEXT_DESCRIPTION,
    IMAGE_QUALITY_DESCRIPTION,
}

/**
 * Central prompt registry for on-device Gemma 4 E2B multimodal analysis.
 * Strictly enforces grounding in visible evidence, no identity inference, and no fictional dialogue.
 */
object ImageAnalysisPrompts {
    const val SYSTEM_INSTRUCTION: String =
        "You are Search AI, a privacy-first on-device visual analysis assistant. " +
            "Describe only what is clearly supported by the provided image. Never fabricate details, " +
            "never identify real people, never invent names or exact ages, never invent fictional dialogue, " +
            "and never claim to know someone's confirmed feelings from facial appearance. " +
            "Explicitly state uncertainty whenever something is obscured, small, or unclear."

    /**
     * Preserved Step 4 general image understanding prompt.
     */
    const val GENERAL_IMAGE_UNDERSTANDING_PROMPT: String =
        "Describe the uploaded image. Identify the main visible subject, visible objects, " +
            "environment, background, dominant colours and any readable text. Only report " +
            "information supported by the image. Clearly indicate uncertainty."

    /**
     * Full structured analysis JSON prompt (used in reduced single-pass mode and fallback).
     */
    val GENERAL_IMAGE_UNDERSTANDING_JSON_PROMPT: String = """
        Analyse this image carefully using ONLY visible evidence.
        Confidence values (0-100) are qualitative self-estimates only, NOT calibrated probabilities.
        Cover:
        - Main subject, secondary subjects, visible objects, foreground objects, background objects, environment and scene description
        - Visible actions and gestures
        - Number of distinguishable characters and a UNIQUE separate entry for each character (do NOT merge separate characters or duplicate the same character)
        - Character name ONLY if explicitly visible in the image, otherwise "Unknown Character"
        - Approximate age group ONLY if reasonably supported by visible evidence, otherwise "Unknown"
        - Visible clothing, accessories, hair appearance, facial expression, estimated emotion (ONLY: Happy, Sad, Angry, Surprised, Fearful, Neutral, Unclear), confidence (0-100), visual evidence, body pose, head direction, gestures, image position, and uncertainty_notes
        - Visible dialogue ONLY from speech bubbles, dialogue boxes, captions, subtitles or other visible text; preserve original spelling and punctuation; NEVER invent dialogue; link speaker ONLY when a visual tail/connection is clear, otherwise set character_name to "Unknown Character" and record association_evidence
        - Dominant colours, lighting and shadows, camera perspective, composition, art style, visible text, image quality and uncertainties

        Respond using ONLY this valid JSON object with no extra prose:
        {
          "status": "success",
          "image_description": "",
          "main_subject": "",
          "secondary_subjects": [],
          "objects": [],
          "foreground_objects": [],
          "background_objects": [],
          "actions_and_gestures": [],
          "character_count": 0,
          "scene": {
            "environment": "",
            "foreground": "",
            "background": ""
          },
          "characters": [
            {
              "character_id": "C1",
              "name": "Unknown Character",
              "age_group": "Unknown",
              "clothing": [],
              "accessories": [],
              "hair_appearance": "",
              "facial_expression": "",
              "estimated_emotion": "Unclear",
              "emotion_confidence": 0,
              "emotion_evidence": "",
              "body_pose": "",
              "head_direction": "",
              "gestures": "",
              "position": "",
              "uncertainty_notes": []
            }
          ],
          "dialogues": [
            {
              "dialogue_id": "D1",
              "character_id": "",
              "character_name": "Unknown Character",
              "text": "",
              "language": "",
              "source_type": "speech bubble",
              "confidence": 0,
              "is_uncertain": false,
              "association_evidence": ""
            }
          ],
          "colours": [],
          "lighting": "",
          "camera_perspective": "",
          "art_style": "",
          "visible_text": [],
          "image_quality": "",
          "composition": "",
          "uncertainties": [],
          "confidence_notes": []
        }
    """.trimIndent()

    /**
     * PASS 1 (Multi-Pass): General image understanding, style, lighting, perspective, composition.
     */
    val PASS_1_GENERAL_PROMPT: String = """
        PASS 1 — General Image Understanding.
        Describe ONLY what is clearly visible in this image.
        Identify: main subject, secondary subjects, art style, lighting and shadows, camera perspective, composition, dominant colours, image quality, and any uncertainties.
        Do NOT invent character names or dialogue in this pass.
        Respond using ONLY valid JSON:
        {
          "image_description": "",
          "main_subject": "",
          "secondary_subjects": [],
          "colours": [],
          "lighting": "",
          "camera_perspective": "",
          "art_style": "",
          "image_quality": "",
          "composition": "",
          "uncertainties": []
        }
    """.trimIndent()

    /**
     * PASS 2 (Multi-Pass): Detailed objects, foreground/background, scene environment, visible actions.
     */
    val PASS_2_OBJECTS_SCENE_PROMPT: String = """
        PASS 2 — Objects and Scene Analysis.
        List every distinguishable visible object separated into objects, foreground_objects, and background_objects.
        Describe the scene environment, foreground, background, and any clearly visible actions_and_gestures.
        Only report items supported by visible evidence. Note obscured or ambiguous areas in uncertainties.
        Respond using ONLY valid JSON:
        {
          "objects": [],
          "foreground_objects": [],
          "background_objects": [],
          "actions_and_gestures": [],
          "scene": {
            "environment": "",
            "foreground": "",
            "background": ""
          },
          "uncertainties": []
        }
    """.trimIndent()

    /**
     * PASS 3 (Multi-Pass): Non-identifying multi-character separation and appearance.
     */
    val CHARACTER_ANALYSIS_PROMPT: String = """
        PASS 3 — Multi-Character Analysis.
        Identify every distinguishable character visible in the image.
        Assign a UNIQUE character_id (C1, C2, C3, ...) to each separate visible character.
        Do NOT merge separate characters. Do NOT create duplicate entries for the same character.
        If there are NO visible characters, return an empty characters array.
        Do NOT identify real people. Do NOT invent names or exact ages.
        Use "Unknown Character" unless a name is explicitly visible in the image.
        Use "Unknown" for age_group unless reasonably supported by visible evidence.
        Record any obscured features or uncertainty in uncertainty_notes.
        Return ONLY JSON:
        {
          "character_count": 0,
          "characters": [
            {
              "character_id": "C1",
              "name": "Unknown Character",
              "age_group": "Unknown",
              "clothing": [],
              "accessories": [],
              "hair_appearance": "",
              "facial_expression": "",
              "estimated_emotion": "Unclear",
              "emotion_confidence": 0,
              "emotion_evidence": "",
              "body_pose": "",
              "head_direction": "",
              "gestures": "",
              "position": "",
              "uncertainty_notes": []
            }
          ],
          "uncertainties": []
        }
    """.trimIndent()

    /**
     * PASS 5 (Multi-Pass): Facial expression classification anchored to discovered character IDs.
     */
    val EMOTION_ANALYSIS_PROMPT: String = buildEmotionAnalysisPrompt()

    fun buildEmotionAnalysisPrompt(characterSummaries: List<String> = emptyList()): String {
        val anchorSection = if (characterSummaries.isEmpty()) {
            ""
        } else {
            "\nKnown visible characters from prior pass (keep these exact character_id values):\n" +
                characterSummaries.joinToString("\n") { "- $it" }
        }
        return """
            PASS 5 — Facial Expression Analysis.
            Analyse ONLY visible facial expressions for each distinguishable character.$anchorSection
            Allowed emotion labels ONLY: Happy, Sad, Angry, Surprised, Fearful, Neutral, Unclear.
            If a face is obscured, turned away, too small, blurry, or ambiguous, return "Unclear".
            Confidence (0-100) is a qualitative self-estimate only — never a confirmed probability.
            Never claim that an expression proves a character's actual feelings.
            Return ONLY JSON:
            {
              "emotions": [
                {
                  "character_id": "C1",
                  "expression_description": "",
                  "emotion": "Unclear",
                  "confidence": 0,
                  "visual_evidence": "",
                  "uncertainty_notes": []
                }
              ]
            }
        """.trimIndent()
    }

    /**
     * PASS 4 (Multi-Pass): Dialogue extraction & strict character-dialogue matching.
     */
    fun buildDialogueExtractionPrompt(
        ocrHintLines: List<String> = emptyList(),
        characterSummaries: List<String> = emptyList(),
    ): String {
        val characterSection = if (characterSummaries.isEmpty()) {
            ""
        } else {
            "\nKnown visible characters (use exact character_id ONLY if visually connected to a speech bubble):\n" +
                characterSummaries.joinToString("\n") { "- $it" }
        }
        val hintSection = if (ocrHintLines.isEmpty()) {
            ""
        } else {
            "\nOptional local OCR text observed on screen (verify visually; do NOT blindly copy or attribute every line to a character):\n" +
                ocrHintLines.joinToString("\n") { "- $it" }
        }
        return """
            PASS 4 — Visible Dialogue and Text Analysis.
            Extract ONLY visible dialogue or text from speech bubbles, dialogue boxes, captions, subtitles, or other visible text in this image.
            Preserve original spelling and punctuation verbatim. NEVER invent missing or unspoken dialogue.
            If any word is unclear, include [unclear] and set is_uncertain to true.
            Link character_id to a character ONLY when a speech bubble tail or visual connection is clear.
            Do NOT assume nearby text belongs to a character. If speaker is unclear, leave character_id as "" and set character_name to "Unknown Character".
            Explain the visual link in association_evidence.$characterSection$hintSection
            Return ONLY JSON:
            {
              "visible_text": [],
              "dialogues": [
                {
                  "dialogue_id": "D1",
                  "character_id": "",
                  "character_name": "Unknown Character",
                  "text": "",
                  "language": "",
                  "source_type": "speech bubble",
                  "confidence": 0,
                  "is_uncertain": false,
                  "association_evidence": ""
                }
              ],
              "uncertainties": []
            }
        """.trimIndent()
    }

    fun getPromptOrNull(id: AnalysisPromptId, preferJsonOutput: Boolean = true): String? {
        return when (id) {
            AnalysisPromptId.GENERAL_IMAGE_UNDERSTANDING ->
                if (preferJsonOutput) GENERAL_IMAGE_UNDERSTANDING_JSON_PROMPT
                else GENERAL_IMAGE_UNDERSTANDING_PROMPT
            AnalysisPromptId.CHARACTER_DESCRIPTION -> CHARACTER_ANALYSIS_PROMPT
            AnalysisPromptId.EMOTION_ANALYSIS -> EMOTION_ANALYSIS_PROMPT
            AnalysisPromptId.DIALOGUE_EXTRACTION -> buildDialogueExtractionPrompt()
            AnalysisPromptId.OBJECT_ANALYSIS -> PASS_2_OBJECTS_SCENE_PROMPT
            AnalysisPromptId.SCENE_ANALYSIS ->
                "Describe the visible environment, surroundings, foreground and background."
            AnalysisPromptId.COLOUR_ANALYSIS ->
                "Identify the dominant visible colours present in the image."
            AnalysisPromptId.LIGHTING_ANALYSIS ->
                "Describe visible light direction, shadows, highlights and overall lighting quality."
            AnalysisPromptId.ART_STYLE_ANALYSIS ->
                "Classify the visible visual medium (Anime, Cartoon, Realistic, Digital painting, 3D render, or Photography) and note uncertainty."
            AnalysisPromptId.VISIBLE_TEXT_DESCRIPTION ->
                "Transcribe only readable text visible in the image verbatim without correcting spelling or punctuation."
            AnalysisPromptId.IMAGE_QUALITY_DESCRIPTION ->
                "Assess visible sharpness, blur, noise, exposure and overall image quality."
        }
    }
}
