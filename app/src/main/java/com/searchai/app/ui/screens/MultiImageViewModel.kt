package com.searchai.app.ui.screens

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.searchai.app.ai.analysis.AnalysisExecutionMode
import com.searchai.app.ai.analysis.BatchAnalysisCoordinator
import com.searchai.app.ai.analysis.MultiImageComparisonEngine
import com.searchai.app.ai.analysis.SingleImageExecutionOutput
import com.searchai.app.ai.compatibility.DeviceCompatibilityChecker
import com.searchai.app.data.image.HistoryImageManager
import com.searchai.app.data.image.ImageMetadataReader
import com.searchai.app.data.image.ImageProcessor
import com.searchai.app.data.image.ImageSource
import com.searchai.app.data.image.ImageStorageManager
import com.searchai.app.data.image.ImageValidationResult
import com.searchai.app.data.image.ImageValidator
import com.searchai.app.data.local.SearchAiDatabase
import com.searchai.app.data.repository.AnalysisHistoryRepositoryImpl
import com.searchai.app.data.repository.BatchReportRepository
import com.searchai.app.domain.model.BatchImageItem
import com.searchai.app.domain.model.BatchItemStatus
import com.searchai.app.domain.model.BatchReportTab
import com.searchai.app.domain.model.CombinedBatchReport
import com.searchai.app.domain.model.ExportFormat
import com.searchai.app.domain.model.IndividualBatchReport
import com.searchai.app.domain.model.SaveReportRequest
import com.searchai.app.domain.model.SavedAnalysisPayload
import com.searchai.app.domain.model.SavedBatchReport
import com.searchai.app.domain.model.SavedOcrPayload
import com.searchai.app.utils.BatchReportExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Pending SAF export request for combined multi-image TXT/JSON reports.
 */
data class PendingBatchExport(
    val format: ExportFormat,
    val suggestedFileName: String,
    val content: String,
)

@Immutable
data class MultiImageUiState(
    val items: List<BatchImageItem> = emptyList(),
    val maxImagesAllowed: Int = 6,
    val isPreparingImages: Boolean = false,
    val isBatchRunning: Boolean = false,
    val currentImageIndex: Int? = null,
    val overallProgress: Float = 0f,
    val currentBatchId: String = "",
    val batchTitle: String = "Multi-Image Comparison",
    val activeReport: CombinedBatchReport? = null,
    val activeTab: BatchReportTab = BatchReportTab.ALL_IMAGES,
    val savedBatchReports: List<SavedBatchReport> = emptyList(),
    val thumbnails: Map<String, Bitmap> = emptyMap(),
    val replaceTargetItemId: String? = null,
    val pendingExport: PendingBatchExport? = null,
    val pendingShareText: String? = null,
    val deleteConfirmBatchId: Long? = null,
    val deleteConfirmBatchTitle: String? = null,
    val infoMessage: String? = null,
    val errorMessage: String? = null,
) {
    val completedCount: Int get() = items.count { it.status == BatchItemStatus.COMPLETED }
    val failedCount: Int get() = items.count { it.status == BatchItemStatus.FAILED }
    val pendingCount: Int get() = items.count {
        it.status == BatchItemStatus.PENDING || it.status == BatchItemStatus.PREPARING || it.status == BatchItemStatus.CANCELLED
    }
    val hasResumableWork: Boolean get() = !isBatchRunning && items.isNotEmpty() && items.any { it.status != BatchItemStatus.COMPLETED }
}

/**
 * Owns multi-image selection, bounded validation/preparation, sequential [BatchAnalysisCoordinator],
 * Room v3 batch persistence, SAF export/share, and bounded thumbnail caching (6 GB RAM friendly).
 */
class MultiImageViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val storageManager = ImageStorageManager(application)
    private val metadataReader = ImageMetadataReader(application)
    private val validator = ImageValidator(application, metadataReader)
    private val processor = ImageProcessor(application, storageManager)
    private val compatibilityChecker = DeviceCompatibilityChecker(application)
    private val historyImageManager = HistoryImageManager(application)

    private val database = SearchAiDatabase.getInstance(application)
    private val historyRepository = AnalysisHistoryRepositoryImpl(
        historyDao = database.analysisHistoryDao(),
        imageMetadataDao = database.imageMetadataDao(),
        imageManager = historyImageManager,
    )
    private val batchRepository = BatchReportRepository(database.batchReportDao())
    private val coordinator = BatchAnalysisCoordinator()

    // Bounded small thumbnail LRU cache — never holds full-resolution images in RAM.
    private val thumbnailCache = object : LruCache<String, Bitmap>(MAX_CACHED_THUMBNAILS) {}

    private val _uiState = MutableStateFlow(MultiImageUiState())
    val uiState: StateFlow<MultiImageUiState> = _uiState.asStateFlow()

    private var batchJob: Job? = null
    private var completedReportsBuffer: MutableList<IndividualBatchReport> = mutableListOf()

    init {
        val compat = compatibilityChecker.evaluate()
        val limit = BatchAnalysisCoordinator.recommendedMaxImages(compat.totalRamBytes, compat.isLowRamDevice)
        _uiState.update { it.copy(maxImagesAllowed = limit) }

        viewModelScope.launch {
            batchRepository.observeAllBatchReports().collect { saved ->
                _uiState.update { it.copy(savedBatchReports = saved) }
            }
        }
    }

    fun onMultipleImagesPicked(uris: List<Uri>) {
        if (uris.isEmpty()) {
            _uiState.update { it.copy(infoMessage = "Multi-image selection cancelled.") }
            return
        }
        val state = _uiState.value
        val remainingSlots = (state.maxImagesAllowed - state.items.size).coerceAtLeast(0)
        if (remainingSlots <= 0) {
            _uiState.update {
                it.copy(errorMessage = "Maximum ${state.maxImagesAllowed} images allowed on this device memory profile.")
            }
            return
        }
        val incoming = uris.take(remainingSlots)
        val skipped = uris.size - incoming.size

        viewModelScope.launch {
            _uiState.update { it.copy(isPreparingImages = true, errorMessage = null) }
            val compat = compatibilityChecker.evaluate()
            val added = mutableListOf<BatchImageItem>()
            var invalidCount = 0

            val startIdx = _uiState.value.items.size + 1
            incoming.forEachIndexed { offset, uri ->
                tryPersistReadPermission(uri)
                val prepared = prepareBatchItem(
                    index = startIdx + offset,
                    uri = uri,
                    maxDim = compat.maxRecommendedImageDimension,
                )
                if (prepared != null) {
                    added.add(prepared)
                    prepared.previewFilePath?.let { requestThumbnail(it) }
                } else {
                    invalidCount++
                }
            }

            _uiState.update { current ->
                val updated = reindexItems(current.items + added)
                val notes = buildList {
                    if (added.isNotEmpty()) add("Added ${added.size} image(s).")
                    if (invalidCount > 0) add("$invalidCount invalid image(s) skipped.")
                    if (skipped > 0) add("$skipped skipped (limit ${current.maxImagesAllowed}).")
                }.joinToString(" ")
                current.copy(
                    items = updated,
                    isPreparingImages = false,
                    infoMessage = notes.ifBlank { null },
                )
            }
        }
    }

    fun requestReplaceImage(itemId: String) {
        _uiState.update { it.copy(replaceTargetItemId = itemId) }
    }

    fun onReplaceImagePicked(uri: Uri?) {
        val targetId = _uiState.value.replaceTargetItemId
        _uiState.update { it.copy(replaceTargetItemId = null) }
        if (uri == null || targetId == null) return

        viewModelScope.launch {
            _uiState.update { it.copy(isPreparingImages = true, errorMessage = null) }
            tryPersistReadPermission(uri)
            val compat = compatibilityChecker.evaluate()
            val currentItems = _uiState.value.items
            val idx = currentItems.indexOfFirst { it.itemId == targetId }
            if (idx < 0) {
                _uiState.update { it.copy(isPreparingImages = false) }
                return@launch
            }
            val old = currentItems[idx]
            val replaced = prepareBatchItem(old.index, uri, compat.maxRecommendedImageDimension)
            if (replaced == null) {
                _uiState.update {
                    it.copy(
                        isPreparingImages = false,
                        errorMessage = "Selected replacement image is invalid or unreadable.",
                    )
                }
                return@launch
            }
            cleanupTempFiles(old)
            replaced.previewFilePath?.let { requestThumbnail(it) }
            completedReportsBuffer.removeAll { it.itemId == old.itemId }

            _uiState.update { state ->
                val updated = state.items.toMutableList()
                updated[idx] = replaced
                state.copy(
                    items = reindexItems(updated),
                    isPreparingImages = false,
                    infoMessage = "Image ${old.index} replaced.",
                )
            }
        }
    }

    fun removeImage(itemId: String) {
        if (_uiState.value.isBatchRunning) return
        val removed = _uiState.value.items.firstOrNull { it.itemId == itemId } ?: return
        cleanupTempFiles(removed)
        completedReportsBuffer.removeAll { it.itemId == itemId }
        _uiState.update { state ->
            state.copy(
                items = reindexItems(state.items.filterNot { it.itemId == itemId }),
                infoMessage = "Removed ${removed.fileName}.",
            )
        }
    }

    fun clearSelection() {
        if (_uiState.value.isBatchRunning) return
        _uiState.value.items.forEach(::cleanupTempFiles)
        completedReportsBuffer.clear()
        thumbnailCache.evictAll()
        _uiState.update {
            it.copy(
                items = emptyList(),
                activeReport = null,
                thumbnails = emptyMap(),
                overallProgress = 0f,
                currentBatchId = "",
                infoMessage = "Selection cleared.",
            )
        }
    }

    fun setActiveTab(tab: BatchReportTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun requestThumbnail(path: String?) {
        if (path.isNullOrBlank()) return
        if (thumbnailCache.get(path) != null) return
        viewModelScope.launch {
            val bmp = historyImageManager.loadBitmap(path, maxDimension = THUMBNAIL_MAX_DIM)
            if (bmp != null) {
                thumbnailCache.put(path, bmp)
                _uiState.update { state ->
                    state.copy(thumbnails = state.thumbnails + (path to bmp))
                }
            }
        }
    }

    /**
     * Starts (or resumes pending items in) sequential batch analysis reusing the loaded Gemma 4 E2B engine.
     */
    fun startOrResumeBatch(
        mode: AnalysisExecutionMode,
        modelIdentifier: String,
        analyzeSingle: suspend (String, AnalysisExecutionMode) -> Result<SingleImageExecutionOutput>,
        resumePendingOnly: Boolean = false,
        onComplete: () -> Unit = {},
    ) {
        val state = _uiState.value
        if (state.items.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Select at least one image first.") }
            return
        }
        if (coordinator.isRunning || batchJob?.isActive == true) {
            _uiState.update { it.copy(infoMessage = "Batch analysis is already running.") }
            return
        }

        val batchId = if (resumePendingOnly && state.currentBatchId.isNotBlank()) {
            state.currentBatchId
        } else {
            "batch_${UUID.randomUUID().toString().take(8)}"
        }
        val title = state.batchTitle.ifBlank { "Multi-Image Comparison (${state.items.size} images)" }
        val startItems = if (resumePendingOnly) {
            state.items.map {
                if (it.status == BatchItemStatus.CANCELLED || it.status == BatchItemStatus.FAILED) {
                    it.copy(status = BatchItemStatus.PENDING, errorMessage = null)
                } else {
                    it
                }
            }
        } else {
            completedReportsBuffer.clear()
            state.items.map { it.copy(status = BatchItemStatus.PENDING, errorMessage = null, durationMs = 0L) }
        }

        batchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    currentBatchId = batchId,
                    isBatchRunning = true,
                    items = startItems,
                    errorMessage = null,
                    infoMessage = null,
                )
            }

            val result = coordinator.runBatch(
                batchId = batchId,
                title = title,
                initialItems = startItems,
                existingReports = if (resumePendingOnly) completedReportsBuffer.toList() else emptyList(),
                analyzeSingle = { item ->
                    val path = item.processingFilePath
                    if (path.isNullOrBlank()) {
                        Result.failure(IllegalStateException("Prepared image file missing for ${item.fileName}."))
                    } else {
                        analyzeSingle(path, mode).map { out ->
                            // Persist deduplicated image copy so reopened reports survive cache cleanup & restarts.
                            val persisted = historyImageManager.persistImage(
                                sourceFilePath = path,
                                sourceUriString = item.uriString,
                                preferredMimeType = item.mimeType,
                            ).getOrNull()
                            out.copy(managedImagePath = persisted?.managedPath.orEmpty())
                        }
                    }
                },
                onItemCompleted = { item, indReport ->
                    completedReportsBuffer.removeAll { it.itemId == indReport.itemId }
                    completedReportsBuffer.add(indReport)
                    // Incrementally save individual completed report into Room `analysis_history`.
                    historyRepository.saveReport(
                        SaveReportRequest(
                            title = "${item.fileName} (Batch)",
                            imageUri = item.uriString,
                            sourceFilePath = item.processingFilePath,
                            imageName = item.fileName,
                            imageWidth = item.widthPx,
                            imageHeight = item.heightPx,
                            imageSize = item.sizeBytes,
                            mimeType = item.mimeType,
                            modelIdentifier = modelIdentifier,
                            payload = SavedAnalysisPayload(
                                structured = indReport.structured,
                                ocr = indReport.ocr,
                                rawAiOutput = indReport.rawAiOutput,
                                backendUsed = indReport.backendUsed,
                                inferenceDurationMs = indReport.inferenceDurationMs,
                                visionInputVerified = true,
                                mimeType = item.mimeType,
                                formatLabel = item.formatLabel,
                                orientationDegrees = item.orientationDegrees,
                            ),
                        ),
                    )
                },
                onProgress = { snapshot ->
                    _uiState.update {
                        it.copy(
                            items = snapshot.items,
                            currentImageIndex = snapshot.currentImageIndex,
                            overallProgress = snapshot.overallProgressFraction,
                            isBatchRunning = snapshot.isRunning,
                        )
                    }
                },
            )

            result.fold(
                onSuccess = { combined ->
                    // Save combined report incrementally/automatically in Room v3 `batch_reports`.
                    batchRepository.saveOrUpdate(combined)
                    _uiState.update {
                        it.copy(
                            isBatchRunning = false,
                            currentImageIndex = null,
                            activeReport = combined,
                            activeTab = BatchReportTab.ALL_IMAGES,
                            infoMessage = "Batch finished: ${combined.completedImages}/${combined.totalImages} completed.",
                        )
                    }
                    onComplete()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isBatchRunning = false,
                            currentImageIndex = null,
                            errorMessage = err.message ?: "Batch analysis failed.",
                        )
                    }
                },
            )
        }
    }

    fun cancelBatch() {
        batchJob?.cancel()
    }

    fun openActiveComparison(onReady: () -> Unit) {
        val current = _uiState.value.activeReport
        if (current != null) {
            onReady()
            return
        }
        if (completedReportsBuffer.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Run batch analysis before comparing images.") }
            return
        }
        val combined = MultiImageComparisonEngine.buildCombinedReport(
            batchId = _uiState.value.currentBatchId.ifBlank { "batch_${System.currentTimeMillis()}" },
            title = _uiState.value.batchTitle,
            individualReports = completedReportsBuffer.sortedBy { it.imageIndex },
        )
        _uiState.update { it.copy(activeReport = combined) }
        onReady()
    }

    /**
     * Reopens a previously saved batch report completely offline without triggering AI inference.
     */
    fun openSavedBatchReport(savedId: Long, onReady: () -> Unit) {
        viewModelScope.launch {
            val saved = batchRepository.getById(savedId)
            if (saved == null) {
                _uiState.update { it.copy(errorMessage = "Saved batch report could not be found.") }
                return@launch
            }
            saved.thumbnailPaths.forEach { requestThumbnail(it) }
            _uiState.update {
                it.copy(
                    activeReport = saved.report,
                    currentBatchId = saved.batchId,
                    batchTitle = saved.title,
                    activeTab = BatchReportTab.ALL_IMAGES,
                )
            }
            onReady()
        }
    }

    fun saveActiveReportToHistory() {
        val report = _uiState.value.activeReport ?: return
        viewModelScope.launch {
            batchRepository.saveOrUpdate(report)
            _uiState.update { it.copy(infoMessage = "Combined batch report saved offline.") }
        }
    }

    fun requestDeleteBatch(saved: SavedBatchReport) {
        _uiState.update {
            it.copy(deleteConfirmBatchId = saved.id, deleteConfirmBatchTitle = saved.title)
        }
    }

    fun confirmDeleteBatch() {
        val id = _uiState.value.deleteConfirmBatchId ?: return
        viewModelScope.launch {
            batchRepository.deleteBatchReport(id)
            _uiState.update {
                it.copy(
                    deleteConfirmBatchId = null,
                    deleteConfirmBatchTitle = null,
                    infoMessage = "Batch report deleted. Individual reports remain untouched.",
                )
            }
        }
    }

    fun dismissDeleteDialog() {
        _uiState.update { it.copy(deleteConfirmBatchId = null, deleteConfirmBatchTitle = null) }
    }

    fun prepareExport(format: ExportFormat) {
        val report = _uiState.value.activeReport ?: return
        val content = BatchReportExporter.export(report, format)
        val fileName = BatchReportExporter.buildSuggestedFileName(report.title, format)
        _uiState.update {
            it.copy(pendingExport = PendingBatchExport(format, fileName, content))
        }
    }

    fun writeExportToUri(uri: Uri?, content: String, format: ExportFormat) {
        _uiState.update { it.copy(pendingExport = null) }
        if (uri == null) {
            _uiState.update { it.copy(infoMessage = "Batch export cancelled.") }
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: throw IllegalStateException("Unable to open export file.")
                }
            }
            res.fold(
                onSuccess = { _uiState.update { it.copy(infoMessage = "Exported batch ${format.extension.uppercase()} report.") } },
                onFailure = { e -> _uiState.update { it.copy(errorMessage = e.message ?: "Batch export failed.") } },
            )
        }
    }

    fun clearPendingExport() {
        _uiState.update { it.copy(pendingExport = null) }
    }

    fun prepareShare() {
        val report = _uiState.value.activeReport ?: return
        _uiState.update { it.copy(pendingShareText = BatchReportExporter.exportTxt(report)) }
    }

    fun consumePendingShare() {
        _uiState.update { it.copy(pendingShareText = null) }
    }

    fun notifyMessage(msg: String) {
        _uiState.update { it.copy(infoMessage = msg) }
    }

    fun consumeInfoMessage() {
        _uiState.update { it.copy(infoMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private suspend fun prepareBatchItem(
        index: Int,
        uri: Uri,
        maxDim: Int,
    ): BatchImageItem? = withContext(Dispatchers.IO) {
        when (val validation = validator.validate(uri.toString(), ImageSource.GALLERY)) {
            is ImageValidationResult.Invalid -> null
            is ImageValidationResult.Valid -> {
                val meta = validation.metadata
                val prepared = processor.preparePreviewAndProcessingFiles(
                    uri = uri,
                    metadata = meta,
                    maxPreviewDim = THUMBNAIL_MAX_DIM * 2,
                    maxProcessingDim = maxDim,
                ).getOrNull() ?: return@withContext null

                BatchImageItem(
                    index = index,
                    itemId = UUID.randomUUID().toString().take(8),
                    uriString = uri.toString(),
                    fileName = meta.fileName ?: "image_$index",
                    mimeType = meta.mimeType,
                    formatLabel = meta.formatLabel,
                    widthPx = meta.widthPx,
                    heightPx = meta.heightPx,
                    sizeBytes = meta.sizeBytes,
                    orientationDegrees = meta.orientationDegrees,
                    previewFilePath = prepared.previewFilePath,
                    processingFilePath = prepared.processingFilePath,
                    status = BatchItemStatus.PENDING,
                )
            }
        }
    }

    private fun reindexItems(list: List<BatchImageItem>): List<BatchImageItem> =
        list.mapIndexed { idx, item -> item.copy(index = idx + 1) }

    private fun cleanupTempFiles(item: BatchImageItem) {
        storageManager.deleteTempFileIfOwned(item.previewFilePath)
        storageManager.deleteTempFileIfOwned(item.processingFilePath)
    }

    private fun tryPersistReadPermission(uri: Uri) {
        try {
            getApplication<Application>().contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: Exception) {
            // Optional for Photo Picker URIs; we also copy images into private storage on completion.
        }
    }

    override fun onCleared() {
        batchJob?.cancel()
        thumbnailCache.evictAll()
        super.onCleared()
    }

    companion object {
        private const val MAX_CACHED_THUMBNAILS = 24
        private const val THUMBNAIL_MAX_DIM = 256
    }
}
