package com.searchai.app.ai.analysis

import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.searchai.app.data.image.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Bundled, 100% offline Android OCR engine powered by ML Kit Text Recognition v2.
 *
 * Supported bundled scripts ONLY: Latin and Devanagari (does NOT claim unsupported scripts).
 * Preserves original spelling, punctuation, and line breaks verbatim without silently correcting text.
 * Uses memory-safe bounded decoding (`MAX_OCR_DIMENSION`) suitable for 6 GB RAM phones.
 */
class OCRAnalysisEngine : Closeable {
    private val latinRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer: TextRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    /**
     * Runs bundled on-device OCR across Latin and Devanagari scripts off the main thread.
     */
    suspend fun recognizeText(
        absoluteImagePath: String,
        maxDimension: Int = MAX_OCR_DIMENSION,
    ): Result<OcrAnalysisOutput> = withContext(Dispatchers.IO) {
        val file = File(absoluteImagePath)
        if (!file.exists() || file.length() <= 0L) {
            return@withContext Result.failure(
                IllegalArgumentException("Image file for OCR is missing or empty."),
            )
        }

        val startMs = System.currentTimeMillis()
        val bitmap = decodeBoundedBitmap(file.absolutePath, maxDimension)
            ?: return@withContext Result.failure(
                IllegalStateException("Insufficient memory or unable to decode image for OCR."),
            )

        try {
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            val latinResult = runCatching { awaitTask(latinRecognizer, inputImage) }.getOrNull()
            val devResult = runCatching { awaitTask(devanagariRecognizer, inputImage) }.getOrNull()

            val rawBlocks = mutableListOf<OcrTextBlock>()
            val languages = linkedSetOf<String>()

            latinResult?.let { collectBlocks(it, script = "Latin", rawBlocks, languages) }
            devResult?.let { res ->
                res.textBlocks.forEach { block ->
                    val orderedText = formatOrderedBlockText(block)
                    if (orderedText.isNotBlank() && containsDevanagari(orderedText)) {
                        val lang = block.recognizedLanguage.ifBlank { "hi" }
                        if (lang != "und") languages.add(lang)
                        val (uncertain, reason) = detectTextUncertainty(orderedText)
                        val box = block.boundingBox
                        rawBlocks.add(
                            OcrTextBlock(
                                text = orderedText,
                                language = lang,
                                script = "Devanagari",
                                boundingBoxLabel = box?.toShortString(),
                                isUncertain = uncertain,
                                uncertaintyReason = reason,
                                sortTop = box?.top ?: 0,
                                sortLeft = box?.left ?: 0,
                            ),
                        )
                    }
                }
            }

            val (uniqueBlocks, removedCount) = deduplicateBlocks(rawBlocks)
            val orderedBlocks = sortBlocksInReadingOrder(uniqueBlocks)

            // Preserve original spelling, punctuation, and line breaks verbatim.
            val combinedText = orderedBlocks.joinToString("\n\n") { it.text }
            val duration = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)

            Result.success(
                OcrAnalysisOutput(
                    rawText = combinedText,
                    blocks = orderedBlocks,
                    detectedLanguages = languages.toList(),
                    engineName = ENGINE_LABEL,
                    durationMs = duration,
                    supportedScripts = SUPPORTED_SCRIPTS,
                    duplicatesRemoved = removedCount,
                ),
            )
        } catch (_: OutOfMemoryError) {
            Result.failure(IllegalStateException("Insufficient memory to complete OCR."))
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeBoundedBitmap(path: String, maxDimension: Int) = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            null
        } else {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = ImageProcessor.calculateInSampleSize(
                    srcWidth = bounds.outWidth,
                    srcHeight = bounds.outHeight,
                    reqWidth = maxDimension,
                    reqHeight = maxDimension,
                )
            }
            BitmapFactory.decodeFile(path, opts)
        }
    } catch (_: OutOfMemoryError) {
        null
    } catch (_: Exception) {
        null
    }

    private fun collectBlocks(
        result: Text,
        script: String,
        target: MutableList<OcrTextBlock>,
        languages: MutableSet<String>,
    ) {
        result.textBlocks.forEach { block ->
            val orderedText = formatOrderedBlockText(block)
            if (orderedText.isNotBlank()) {
                val lang = block.recognizedLanguage.ifBlank { "und" }
                if (lang != "und") languages.add(lang)
                val (uncertain, reason) = detectTextUncertainty(orderedText)
                val box = block.boundingBox
                target.add(
                    OcrTextBlock(
                        text = orderedText,
                        language = lang,
                        script = script,
                        boundingBoxLabel = box?.toShortString(),
                        isUncertain = uncertain,
                        uncertaintyReason = reason,
                        sortTop = box?.top ?: 0,
                        sortLeft = box?.left ?: 0,
                    ),
                )
            }
        }
    }

    /**
     * Sorts lines inside a block top-to-bottom / left-to-right while preserving each line verbatim.
     */
    private fun formatOrderedBlockText(block: Text.TextBlock): String {
        if (block.lines.isEmpty()) return block.text
        val sortedLines = block.lines.sortedWith(
            compareBy<Text.Line> { (it.boundingBox?.top ?: 0) / LINE_ROW_TOLERANCE_PX }
                .thenBy { it.boundingBox?.left ?: 0 },
        )
        return sortedLines.joinToString("\n") { it.text }
    }

    private suspend fun awaitTask(recognizer: TextRecognizer, image: InputImage): Text =
        suspendCancellableCoroutine { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (continuation.isActive) continuation.resume(result)
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) continuation.resumeWithException(error)
                }
        }

    override fun close() {
        runCatching { latinRecognizer.close() }
        runCatching { devanagariRecognizer.close() }
    }

    companion object {
        const val ENGINE_LABEL: String = "ML Kit Text Recognition v2 (On-Device: Latin + Devanagari)"
        const val MAX_OCR_DIMENSION: Int = 2048
        private const val LINE_ROW_TOLERANCE_PX: Int = 20
        const val BLOCK_ROW_TOLERANCE_PX: Int = 32

        val SUPPORTED_SCRIPTS: List<String> = listOf("Latin", "Devanagari")

        fun containsDevanagari(text: String): Boolean {
            return text.any { ch -> ch.code in 0x0900..0x097F }
        }

        /**
         * Sorts OCR blocks in natural top-to-bottom, left-to-right reading order using row bands.
         */
        fun sortBlocksInReadingOrder(
            blocks: List<OcrTextBlock>,
            rowTolerancePx: Int = BLOCK_ROW_TOLERANCE_PX,
        ): List<OcrTextBlock> {
            val tol = rowTolerancePx.coerceAtLeast(1)
            return blocks.sortedWith(
                compareBy<OcrTextBlock> { it.sortTop / tol }
                    .thenBy { it.sortLeft },
            )
        }

        /**
         * Deduplicates exact or whitespace-normalized overlapping OCR blocks WITHOUT altering
         * any retained block's verbatim spelling or punctuation.
         */
        fun deduplicateBlocks(blocks: List<OcrTextBlock>): Pair<List<OcrTextBlock>, Int> {
            val seen = LinkedHashSet<String>()
            val result = mutableListOf<OcrTextBlock>()
            var removed = 0
            for (block in blocks) {
                val key = normalizeForDedup(block.text)
                if (key.isEmpty()) continue
                if (seen.add(key)) {
                    result.add(block)
                } else {
                    removed++
                }
            }
            return result to removed
        }

        /**
         * Flags obviously noisy or degraded OCR text without modifying the extracted string.
         */
        fun detectTextUncertainty(text: String): Pair<Boolean, String?> {
            if (text.contains('\uFFFD')) {
                return true to "Contains unrecognized character replacement symbol."
            }
            val visibleChars = text.filterNot { it.isWhitespace() }
            if (visibleChars.isEmpty()) return true to "Whitespace-only text block."
            val controlOrWeird = visibleChars.count { it.isISOControl() }
            if (controlOrWeird > 0) {
                return true to "Contains control characters; verify manually."
            }
            val alnum = visibleChars.count { it.isLetterOrDigit() }
            if (visibleChars.length >= 6 && alnum.toFloat() / visibleChars.length < 0.35f) {
                return true to "High symbol-to-text ratio; possible OCR artifact or stylized font."
            }
            return false to null
        }

        private fun normalizeForDedup(raw: String): String {
            return raw.trim()
                .lowercase()
                .replace(Regex("\\s+"), " ")
        }
    }
}
