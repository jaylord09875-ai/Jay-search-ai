package com.searchai.app

import com.searchai.app.ai.analysis.AiResponseParser
import com.searchai.app.ai.compatibility.DeviceCompatibilityChecker
import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.ai.model.ModelManager
import com.searchai.app.ai.model.ModelStatus
import com.searchai.app.ai.model.OfficialGemmaModelSpec
import com.searchai.app.ai.prompt.AnalysisPromptId
import com.searchai.app.ai.prompt.ImageAnalysisPrompts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class LocalAiStep4Test {
    @Test
    fun modelStatus_containsAllEightRequiredStates() {
        val names = ModelStatus.entries.map { it.name }.toSet()
        assertEquals(
            setOf(
                "NOT_INSTALLED",
                "DOWNLOADING",
                "VERIFYING",
                "INSTALLED",
                "LOADING",
                "READY",
                "RUNNING",
                "ERROR",
            ),
            names,
        )
    }

    @Test
    fun officialModelSpec_hasValidSha256AndHttpsSource() {
        assertTrue(OfficialGemmaModelSpec.REPOSITORY_URL.startsWith("https://huggingface.co/litert-community/"))
        assertTrue(OfficialGemmaModelSpec.DOWNLOAD_URL.startsWith("https://huggingface.co/litert-community/"))
        assertEquals("gemma-4-E2B-it.litertlm", OfficialGemmaModelSpec.ARTIFACT_FILE_NAME)
        assertEquals(64, OfficialGemmaModelSpec.EXPECTED_SHA256.length)
        assertTrue(OfficialGemmaModelSpec.EXPECTED_SIZE_BYTES > 2_000_000_000L)
    }

    @Test
    fun modelManager_buildsResumeHeaderAndVerifiesSha256() {
        assertNull(ModelManager.buildRangeHeader(0L))
        assertEquals("bytes=1024-", ModelManager.buildRangeHeader(1024L))

        val tempFile = File.createTempFile("searchai_sha_test", ".bin")
        try {
            val payload = "search-ai-integrity-check".toByteArray(Charsets.UTF_8)
            tempFile.writeBytes(payload)
            val expectedHex = MessageDigest.getInstance("SHA-256")
                .digest(payload)
                .joinToString("") { "%02x".format(it) }

            assertTrue(ModelManager.verifyFileSha256(tempFile, expectedHex))
            assertFalse(ModelManager.verifyFileSha256(tempFile, "0".repeat(64)))
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun compatibilityChecker_handlesLowRamStorageAbiAndGpuSelection() {
        val unsupportedAbi = DeviceCompatibilityChecker.buildReport(
            totalRamBytes = 8L * GB,
            availableRamBytes = 4L * GB,
            availableStorageBytes = 20L * GB,
            isLowRamDevice = false,
            supportedAbis = listOf("armeabi-v7a"),
            hasOpenClLibrary = true,
        )
        assertFalse(unsupportedAbi.hasRequiredAbi)
        assertFalse(unsupportedAbi.canDownloadModel)
        assertFalse(unsupportedAbi.canLoadModel)

        val lowStorage = DeviceCompatibilityChecker.buildReport(
            totalRamBytes = 8L * GB,
            availableRamBytes = 4L * GB,
            availableStorageBytes = 1L * GB,
            isLowRamDevice = false,
            supportedAbis = listOf("arm64-v8a"),
            hasOpenClLibrary = true,
        )
        assertFalse(lowStorage.isStorageSufficient)
        assertFalse(lowStorage.canDownloadModel)

        val midCpu = DeviceCompatibilityChecker.buildReport(
            totalRamBytes = 4L * GB,
            availableRamBytes = 2L * GB,
            availableStorageBytes = 10L * GB,
            isLowRamDevice = false,
            supportedAbis = listOf("arm64-v8a"),
            hasOpenClLibrary = true,
        )
        assertTrue(midCpu.canDownloadModel)
        assertTrue(midCpu.canLoadModel)
        assertEquals(ExecutionBackend.CPU, midCpu.recommendedBackend)

        val highGpu = DeviceCompatibilityChecker.buildReport(
            totalRamBytes = 12L * GB,
            availableRamBytes = 6L * GB,
            availableStorageBytes = 32L * GB,
            isLowRamDevice = false,
            supportedAbis = listOf("arm64-v8a"),
            hasOpenClLibrary = true,
        )
        assertEquals(ExecutionBackend.GPU, highGpu.recommendedBackend)
    }

    @Test
    fun promptRegistry_populatesStep5Prompts() {
        assertEquals(11, AnalysisPromptId.entries.size)
        val generalPrompt = ImageAnalysisPrompts.getPromptOrNull(
            AnalysisPromptId.GENERAL_IMAGE_UNDERSTANDING,
            preferJsonOutput = false,
        )
        assertEquals(ImageAnalysisPrompts.GENERAL_IMAGE_UNDERSTANDING_PROMPT, generalPrompt)
        assertNotNull(ImageAnalysisPrompts.getPromptOrNull(AnalysisPromptId.CHARACTER_DESCRIPTION))
        assertNotNull(ImageAnalysisPrompts.getPromptOrNull(AnalysisPromptId.EMOTION_ANALYSIS))
        assertNotNull(ImageAnalysisPrompts.getPromptOrNull(AnalysisPromptId.DIALOGUE_EXTRACTION))
    }

    @Test
    fun responseParser_handlesFencedJsonPlainTextAndInvalidJsonSafely() {
        val fenced = """
            Here is the result:
            ```json
            {
              "status": "success",
              "image_description": "A wooden desk beside a window.",
              "main_subject": "Wooden desk",
              "objects": ["desk", "window"],
              "scene": { "environment": "indoor", "background": "wall", "foreground": "desk" },
              "colours": ["brown", "white"],
              "art_style": "Photography",
              "visible_text": [],
              "confidence_notes": ["Background details are partially shadowed."]
            }
            ```
        """.trimIndent()

        val parsedOk = AiResponseParser.parse(
            rawText = fenced,
            backendUsed = ExecutionBackend.CPU,
            inferenceDurationMs = 1234L,
            visionInputVerified = true,
        )
        assertTrue(parsedOk.isValidJson)
        assertNotNull(parsedOk.structured)
        assertEquals("Wooden desk", parsedOk.structured?.mainSubject)
        assertEquals(listOf("desk", "window"), parsedOk.structured?.objects)

        val plain = AiResponseParser.parse(
            rawText = "The image appears to show a cat on a sofa.",
            backendUsed = ExecutionBackend.CPU,
            inferenceDurationMs = 900L,
            visionInputVerified = true,
        )
        assertFalse(plain.isValidJson)
        assertNull(plain.structured)
        assertNotNull(plain.parseError)

        val malformed = AiResponseParser.parse(
            rawText = "{ \"status\": \"success\", \"objects\": [broken }",
            backendUsed = ExecutionBackend.GPU,
            inferenceDurationMs = 800L,
            visionInputVerified = true,
        )
        assertFalse(malformed.isValidJson)
        assertNull(malformed.structured)
        assertTrue(malformed.parseError?.contains("Invalid JSON") == true)
    }

    companion object {
        private const val GB = 1024L * 1024L * 1024L
    }
}
