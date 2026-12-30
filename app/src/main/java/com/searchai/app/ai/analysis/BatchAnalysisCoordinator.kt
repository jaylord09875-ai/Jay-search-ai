package com.searchai.app.ai.analysis

import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.domain.model.BatchImageItem
import com.searchai.app.domain.model.BatchItemStatus
import com.searchai.app.domain.model.CombinedBatchReport
import com.searchai.app.domain.model.IndividualBatchReport
import com.searchai.app.domain.model.SavedOcrPayload
import kotlinx.coroutines.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Snapshot emitted on every sequential batch queue transition (Module 3).
 */
data class BatchProgressSnapshot(
    val batchId: String,
    val items: List<BatchImageItem>,
    val completedReports: List<IndividualBatchReport>,
    val currentImageIndex: Int?,
    val isRunning: Boolean,
    val isCancelled: Boolean,
) {
    val totalCount: Int get() = items.size
    val pendingCount: Int get() = items.count { it.status == BatchItemStatus.PENDING || it.status == BatchItemStatus.PREPARING }
    val completedCount: Int get() = items.count { it.status == BatchItemStatus.COMPLETED }
    val failedCount: Int get() = items.count { it.status == BatchItemStatus.FAILED }
    val cancelledCount: Int get() = items.count { it.status == BatchItemStatus.CANCELLED }
    val overallProgressFraction: Float
        get() = if (totalCount <= 0) 0f else (completedCount + failedCount + cancelledCount).toFloat() / totalCount.toFloat()
}

/**
 * Outcome returned by executing the analyzer lambda for a single image.
 * Keeps [BatchAnalysisCoordinator] 100% unit-testable on JVM while reusing real Step 5/7 engines on Android.
 */
data class SingleImageExecutionOutput(
    val response: ParsedAiResponse,
    val ocrOutput: OcrAnalysisOutput? = null,
    val managedImagePath: String = "",
)

/**
 * Sequential multi-image batch coordinator (Module 3 & Module 10).
 *
 * - Processes ONE image at a time sequentially (never runs concurrent Gemma sessions).
 * - Reuses existing Step 5/7 engines via [analyzeSingle].
 * - Prevents duplicate concurrent batch runs via atomic active guard.
 * - Preserves already-completed individual reports when a batch is cancelled or hits low memory.
 * - Supports resuming pending items by skipping items already in [BatchItemStatus.COMPLETED].
 */
class BatchAnalysisCoordinator {
    private val activeRunFlag = AtomicBoolean(false)

    val isRunning: Boolean
        get() = activeRunFlag.get()

    suspend fun runBatch(
        batchId: String,
        title: String,
        initialItems: List<BatchImageItem>,
        existingReports: List<IndividualBatchReport> = emptyList(),
        analyzeSingle: suspend (BatchImageItem) -> Result<SingleImageExecutionOutput>,
        onItemCompleted: suspend (BatchImageItem, IndividualBatchReport) -> Unit = { _, _ -> },
        onProgress: (BatchProgressSnapshot) -> Unit = {},
    ): Result<CombinedBatchReport> {
        if (initialItems.isEmpty()) {
            return Result.failure(IllegalArgumentException("Select at least one image to analyse."))
        }
        if (!activeRunFlag.compareAndSet(false, true)) {
            return Result.failure(IllegalStateException("A batch analysis is already running."))
        }

        val items = initialItems.toMutableList()
        val reportByItemId = existingReports.associateBy { it.itemId }.toMutableMap()
        var cancelled = false

        fun emit(currentIdx: Int?, running: Boolean) {
            val orderedReports = items.mapNotNull { reportByItemId[it.itemId] }
            onProgress(
                BatchProgressSnapshot(
                    batchId = batchId,
                    items = items.toList(),
                    completedReports = orderedReports,
                    currentImageIndex = currentIdx,
                    isRunning = running,
                    isCancelled = cancelled,
                ),
            )
        }

        try {
            emit(currentIdx = null, running = true)

            for (i in items.indices) {
                val item = items[i]
                // Skip already completed items cleanly when resuming pending work.
                if (item.status == BatchItemStatus.COMPLETED && reportByItemId.containsKey(item.itemId)) {
                    continue
                }

                items[i] = item.copy(status = BatchItemStatus.PROCESSING, errorMessage = null)
                emit(currentIdx = item.index, running = true)

                val startMs = System.currentTimeMillis()
                try {
                    val outcome = analyzeSingle(items[i])
                    val durMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                    outcome.fold(
                        onSuccess = { output ->
                            val doneItem = items[i].copy(
                                status = BatchItemStatus.COMPLETED,
                                durationMs = durMs,
                                errorMessage = null,
                            )
                            val indReport = IndividualBatchReport(
                                imageIndex = doneItem.index,
                                itemId = doneItem.itemId,
                                imageName = doneItem.fileName,
                                managedImagePath = output.managedImagePath,
                                imageWidth = doneItem.widthPx,
                                imageHeight = doneItem.heightPx,
                                imageSizeBytes = doneItem.sizeBytes,
                                status = BatchItemStatus.COMPLETED,
                                structured = output.response.structured,
                                rawAiOutput = output.response.rawText,
                                ocr = SavedOcrPayload.fromOcrOutput(output.ocrOutput),
                                backendUsed = output.response.backendUsed,
                                inferenceDurationMs = output.response.inferenceDurationMs.takeIf { it > 0L } ?: durMs,
                            )
                            items[i] = doneItem
                            reportByItemId[doneItem.itemId] = indReport
                            // Incremental save callback so completed results survive later failure/cancel.
                            onItemCompleted(doneItem, indReport)
                        },
                        onFailure = { error ->
                            val failedItem = items[i].copy(
                                status = BatchItemStatus.FAILED,
                                durationMs = durMs,
                                errorMessage = error.message ?: "Analysis failed for ${item.fileName}.",
                            )
                            val indReport = IndividualBatchReport(
                                imageIndex = failedItem.index,
                                itemId = failedItem.itemId,
                                imageName = failedItem.fileName,
                                imageWidth = failedItem.widthPx,
                                imageHeight = failedItem.heightPx,
                                imageSizeBytes = failedItem.sizeBytes,
                                status = BatchItemStatus.FAILED,
                                backendUsed = ExecutionBackend.CPU,
                                inferenceDurationMs = durMs,
                                errorMessage = failedItem.errorMessage,
                            )
                            items[i] = failedItem
                            reportByItemId[failedItem.itemId] = indReport
                        },
                    )
                } catch (_: CancellationException) {
                    cancelled = true
                    items[i] = items[i].copy(
                        status = BatchItemStatus.CANCELLED,
                        errorMessage = "Cancelled by user.",
                    )
                    // Mark remaining pending items as cancelled cleanly.
                    for (j in i + 1 until items.size) {
                        if (items[j].status == BatchItemStatus.PENDING || items[j].status == BatchItemStatus.PREPARING) {
                            items[j] = items[j].copy(status = BatchItemStatus.CANCELLED, errorMessage = "Cancelled before starting.")
                        }
                    }
                    break
                } catch (oom: OutOfMemoryError) {
                    val durMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                    val failedItem = items[i].copy(
                        status = BatchItemStatus.FAILED,
                        durationMs = durMs,
                        errorMessage = "Insufficient memory (OOM) analysing ${item.fileName}.",
                    )
                    items[i] = failedItem
                    reportByItemId[failedItem.itemId] = IndividualBatchReport(
                        imageIndex = failedItem.index,
                        itemId = failedItem.itemId,
                        imageName = failedItem.fileName,
                        status = BatchItemStatus.FAILED,
                        errorMessage = failedItem.errorMessage ?: oom.message,
                        inferenceDurationMs = durMs,
                    )
                    // Stop processing further images cleanly on OOM while keeping completed ones.
                    break
                }

                emit(currentIdx = item.index, running = true)
            }

            // Fill placeholder records for any cancelled/unprocessed item so combined report counts stay exact.
            val finalReports = items.map { item ->
                reportByItemId[item.itemId] ?: IndividualBatchReport(
                    imageIndex = item.index,
                    itemId = item.itemId,
                    imageName = item.fileName,
                    imageWidth = item.widthPx,
                    imageHeight = item.heightPx,
                    imageSizeBytes = item.sizeBytes,
                    status = item.status,
                    errorMessage = item.errorMessage,
                )
            }

            emit(currentIdx = null, running = false)
            val combined = MultiImageComparisonEngine.buildCombinedReport(
                batchId = batchId,
                title = title,
                individualReports = finalReports,
            )
            return Result.success(combined)
        } finally {
            activeRunFlag.set(false)
        }
    }

    companion object {
        /**
         * Memory-aware batch selection limit tuned for 6 GB RAM phones (Module 1 & Module 10).
         */
        fun recommendedMaxImages(totalRamBytes: Long, isLowRamDevice: Boolean): Int = when {
            isLowRamDevice -> 2
            totalRamBytes < 5L * 1024L * 1024L * 1024L -> 4
            totalRamBytes < 7L * 1024L * 1024L * 1024L -> 6
            else -> 8
        }
    }
}
