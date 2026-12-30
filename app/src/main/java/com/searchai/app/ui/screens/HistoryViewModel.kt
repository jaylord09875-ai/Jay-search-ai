package com.searchai.app.ui.screens

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.searchai.app.ai.analysis.OcrAnalysisOutput
import com.searchai.app.ai.analysis.ParsedAiResponse
import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.data.image.HistoryImageManager
import com.searchai.app.data.image.SelectedImageMetadata
import com.searchai.app.data.local.SearchAiDatabase
import com.searchai.app.data.repository.AnalysisHistoryRepositoryImpl
import com.searchai.app.domain.model.ExportFormat
import com.searchai.app.domain.model.HistoryFilter
import com.searchai.app.domain.model.SaveReportRequest
import com.searchai.app.domain.model.SaveReportResult
import com.searchai.app.domain.model.SavedAnalysisPayload
import com.searchai.app.domain.model.SavedHistoryReport
import com.searchai.app.domain.model.SavedOcrPayload
import com.searchai.app.domain.usecase.DeleteAnalysisUseCase
import com.searchai.app.domain.usecase.ExportAnalysisUseCase
import com.searchai.app.domain.usecase.GetAnalysisHistoryUseCase
import com.searchai.app.domain.usecase.SaveAnalysisUseCase
import com.searchai.app.domain.usecase.SearchAnalysisHistoryUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Dialogs owned by [HistoryViewModel].
 */
sealed interface HistoryDialog {
    data object None : HistoryDialog
    data class SaveReport(
        val suggestedTitle: String,
        val existingReportId: Long? = null,
        val duplicateTitle: String? = null,
    ) : HistoryDialog
    data class RenameReport(val reportId: Long, val currentTitle: String) : HistoryDialog
    data class DeleteOne(val reportId: Long, val title: String) : HistoryDialog
    data class DeleteSelected(val count: Int) : HistoryDialog
    data object DeleteAll : HistoryDialog
}

/**
 * Pending SAF export document request written cleanly without storage permissions.
 */
data class PendingExportDocument(
    val format: ExportFormat,
    val suggestedFileName: String,
    val content: String,
)

@Immutable
data class HistoryUiState(
    val allReports: List<SavedHistoryReport> = emptyList(),
    val filteredReports: List<SavedHistoryReport> = emptyList(),
    val searchQuery: String = "",
    val selectedFilter: HistoryFilter = HistoryFilter.ALL,
    val isSelectionMode: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val activeReport: SavedHistoryReport? = null,
    val activeReportBitmap: Bitmap? = null,
    val activeReportEditedDialogues: Map<String, String> = emptyMap(),
    val thumbnails: Map<String, Bitmap> = emptyMap(),
    val activeDialog: HistoryDialog = HistoryDialog.None,
    val pendingExport: PendingExportDocument? = null,
    val pendingShareText: String? = null,
    val infoMessage: String? = null,
    val errorMessage: String? = null,
) {
    val favouriteReports: List<SavedHistoryReport>
        get() = filteredReports.filter { it.isFavourite }

    val recentReports: List<SavedHistoryReport>
        get() {
            val cutoff = System.currentTimeMillis() - GetAnalysisHistoryUseCase.RECENT_WINDOW_MS
            return filteredReports.filter { !it.isFavourite && it.analysisDateEpochMs >= cutoff }
        }

    val olderReports: List<SavedHistoryReport>
        get() {
            val cutoff = System.currentTimeMillis() - GetAnalysisHistoryUseCase.RECENT_WINDOW_MS
            return filteredReports.filter { !it.isFavourite && it.analysisDateEpochMs < cutoff }
        }
}

/**
 * Manages offline Room persistence, search/filtering, favourites, renaming, multi-select deletion,
 * restart-safe image thumbnails, and SAF export/share flows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val database = SearchAiDatabase.getInstance(application)
    private val imageManager = HistoryImageManager(application)
    private val repository = AnalysisHistoryRepositoryImpl(
        historyDao = database.analysisHistoryDao(),
        imageMetadataDao = database.imageMetadataDao(),
        imageManager = imageManager,
    )

    private val saveUseCase = SaveAnalysisUseCase(repository)
    private val getUseCase = GetAnalysisHistoryUseCase(repository)
    private val searchUseCase = SearchAnalysisHistoryUseCase(repository)
    private val deleteUseCase = DeleteAnalysisUseCase(repository)
    private val exportUseCase = ExportAnalysisUseCase()

    private val thumbnailCache = object : LruCache<String, Bitmap>(MAX_CACHED_THUMBNAILS) {}

    private val searchQueryFlow = MutableStateFlow("")
    private val filterFlow = MutableStateFlow(HistoryFilter.ALL)

    private val _uiState = MutableStateFlow(HistoryUiState())
    val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            getUseCase().collect { all ->
                _uiState.update { it.copy(allReports = all) }
                preloadThumbnails(all.take(24))
            }
        }
        viewModelScope.launch {
            combine(searchQueryFlow, filterFlow) { query, filter -> query to filter }
                .flatMapLatest { (query, filter) -> searchUseCase(query, filter) }
                .collect { filtered ->
                    _uiState.update { state ->
                        val validSelected = state.selectedIds.intersect(filtered.map { it.id }.toSet())
                        state.copy(
                            filteredReports = filtered,
                            selectedIds = validSelected,
                            isSelectionMode = state.isSelectionMode && validSelected.isNotEmpty(),
                        )
                    }
                }
        }
    }

    fun onSearchQueryChanged(query: String) {
        searchQueryFlow.value = query
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onFilterSelected(filter: HistoryFilter) {
        filterFlow.value = filter
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun requestThumbnail(managedImagePath: String) {
        if (managedImagePath.isBlank()) return
        if (thumbnailCache.get(managedImagePath) != null) return
        viewModelScope.launch {
            val bmp = imageManager.loadBitmap(managedImagePath, maxDimension = THUMBNAIL_MAX_DIM)
            if (bmp != null) {
                thumbnailCache.put(managedImagePath, bmp)
                _uiState.update { state ->
                    state.copy(thumbnails = state.thumbnails + (managedImagePath to bmp))
                }
            }
        }
    }

    private fun preloadThumbnails(reports: List<SavedHistoryReport>) {
        reports.forEach { report ->
            if (report.managedImagePath.isNotBlank()) {
                requestThumbnail(report.managedImagePath)
            }
        }
    }

    fun openSaveDialog(
        suggestedTitle: String,
        existingReportId: Long? = _uiState.value.activeReport?.id,
    ) {
        _uiState.update {
            it.copy(
                activeDialog = HistoryDialog.SaveReport(
                    suggestedTitle = suggestedTitle.ifBlank { "Untitled Analysis" },
                    existingReportId = existingReportId,
                ),
            )
        }
    }

    fun saveCurrentAnalysis(
        title: String,
        imageMetadata: SelectedImageMetadata?,
        sourceFilePath: String?,
        response: ParsedAiResponse?,
        ocrOutput: OcrAnalysisOutput?,
        editedDialogues: Map<String, String>,
        modelIdentifier: String?,
        updateExistingId: Long? = null,
        forceSaveAsNew: Boolean = false,
    ) {
        viewModelScope.launch {
            val payload = SavedAnalysisPayload(
                structured = response?.structured,
                ocr = SavedOcrPayload.fromOcrOutput(ocrOutput),
                rawAiOutput = response?.rawText.orEmpty(),
                backendUsed = response?.backendUsed ?: ExecutionBackend.CPU,
                inferenceDurationMs = response?.inferenceDurationMs ?: 0L,
                visionInputVerified = response?.visionInputVerified ?: false,
                editedDialogues = editedDialogues,
                mimeType = imageMetadata?.mimeType,
                formatLabel = imageMetadata?.formatLabel,
                orientationDegrees = imageMetadata?.orientationDegrees,
            )

            val request = SaveReportRequest(
                existingReportId = updateExistingId,
                title = title,
                imageUri = imageMetadata?.uriString.orEmpty(),
                sourceFilePath = sourceFilePath ?: _uiState.value.activeReport?.managedImagePath,
                imageName = imageMetadata?.fileName ?: _uiState.value.activeReport?.imageName ?: "image",
                imageWidth = imageMetadata?.widthPx ?: _uiState.value.activeReport?.imageWidth,
                imageHeight = imageMetadata?.heightPx ?: _uiState.value.activeReport?.imageHeight,
                imageSize = imageMetadata?.sizeBytes ?: _uiState.value.activeReport?.imageSize,
                mimeType = imageMetadata?.mimeType ?: _uiState.value.activeReport?.payload?.mimeType,
                modelIdentifier = modelIdentifier ?: _uiState.value.activeReport?.modelIdentifier,
                payload = payload,
                forceSaveAsNew = forceSaveAsNew,
            )

            when (val result = saveUseCase(request)) {
                is SaveReportResult.Saved -> {
                    val refreshed = getUseCase.getById(result.reportId)
                    val bmp = refreshed?.managedImagePath?.let { imageManager.loadBitmap(it, PREVIEW_MAX_DIM) }
                    _uiState.update {
                        it.copy(
                            activeDialog = HistoryDialog.None,
                            activeReport = refreshed,
                            activeReportBitmap = bmp ?: it.activeReportBitmap,
                            activeReportEditedDialogues = refreshed?.payload?.editedDialogues.orEmpty(),
                            infoMessage = if (result.updatedExisting) "Report updated." else "Analysis saved offline.",
                        )
                    }
                }
                is SaveReportResult.DuplicateDetected -> {
                    _uiState.update {
                        it.copy(
                            activeDialog = HistoryDialog.SaveReport(
                                suggestedTitle = title,
                                existingReportId = result.existingReportId,
                                duplicateTitle = result.existingTitle,
                            ),
                            infoMessage = "Matching report already exists. Update it or use Save As.",
                        )
                    }
                }
                is SaveReportResult.Rejected -> {
                    _uiState.update {
                        it.copy(
                            activeDialog = HistoryDialog.None,
                            errorMessage = result.reason,
                        )
                    }
                }
            }
        }
    }

    /**
     * Reopens a saved report completely offline without triggering any AI inference.
     */
    fun openSavedReport(reportId: Long, onReady: () -> Unit) {
        viewModelScope.launch {
            val report = getUseCase.getById(reportId)
            if (report == null) {
                _uiState.update { it.copy(errorMessage = "Saved report could not be found.") }
                return@launch
            }
            val bitmap = imageManager.loadBitmap(report.managedImagePath, maxDimension = PREVIEW_MAX_DIM)
            _uiState.update {
                it.copy(
                    activeReport = report,
                    activeReportBitmap = bitmap,
                    activeReportEditedDialogues = report.payload.editedDialogues,
                )
            }
            onReady()
        }
    }

    fun clearActiveReport() {
        _uiState.update {
            it.copy(
                activeReport = null,
                activeReportBitmap = null,
                activeReportEditedDialogues = emptyMap(),
            )
        }
    }

    fun saveEditedDialogueForActiveReport(dialogueId: String, updatedText: String) {
        val current = _uiState.value.activeReport ?: return
        val updatedEdits = _uiState.value.activeReportEditedDialogues.toMutableMap().apply {
            put(dialogueId, updatedText)
        }
        val updatedPayload = current.payload.copy(editedDialogues = updatedEdits)
        viewModelScope.launch {
            saveUseCase(
                SaveReportRequest(
                    existingReportId = current.id,
                    title = current.title,
                    imageUri = current.imageUri,
                    sourceFilePath = current.managedImagePath,
                    imageName = current.imageName,
                    imageWidth = current.imageWidth,
                    imageHeight = current.imageHeight,
                    imageSize = current.imageSize,
                    mimeType = current.payload.mimeType,
                    modelIdentifier = current.modelIdentifier,
                    payload = updatedPayload,
                ),
            )
            _uiState.update {
                it.copy(
                    activeReportEditedDialogues = updatedEdits,
                    activeReport = current.copy(payload = updatedPayload),
                    infoMessage = "Dialogue edit saved to report.",
                )
            }
        }
    }

    fun revertDialogueEditForActiveReport(dialogueId: String) {
        val current = _uiState.value.activeReport ?: return
        val updatedEdits = _uiState.value.activeReportEditedDialogues.toMutableMap().apply {
            remove(dialogueId)
        }
        val updatedPayload = current.payload.copy(editedDialogues = updatedEdits)
        viewModelScope.launch {
            saveUseCase(
                SaveReportRequest(
                    existingReportId = current.id,
                    title = current.title,
                    imageUri = current.imageUri,
                    sourceFilePath = current.managedImagePath,
                    imageName = current.imageName,
                    imageWidth = current.imageWidth,
                    imageHeight = current.imageHeight,
                    imageSize = current.imageSize,
                    mimeType = current.payload.mimeType,
                    modelIdentifier = current.modelIdentifier,
                    payload = updatedPayload,
                ),
            )
            _uiState.update {
                it.copy(
                    activeReportEditedDialogues = updatedEdits,
                    activeReport = current.copy(payload = updatedPayload),
                    infoMessage = "Reverted to original extracted text.",
                )
            }
        }
    }

    fun toggleFavourite(report: SavedHistoryReport) {
        viewModelScope.launch {
            val next = !report.isFavourite
            saveUseCase.setFavourite(report.id, next)
            _uiState.update { state ->
                state.copy(
                    activeReport = if (state.activeReport?.id == report.id) {
                        state.activeReport.copy(isFavourite = next)
                    } else {
                        state.activeReport
                    },
                    infoMessage = if (next) "Added to favourites." else "Removed from favourites.",
                )
            }
        }
    }

    fun openRenameDialog(report: SavedHistoryReport) {
        _uiState.update {
            it.copy(activeDialog = HistoryDialog.RenameReport(report.id, report.title))
        }
    }

    fun confirmRename(reportId: Long, newTitle: String) {
        viewModelScope.launch {
            saveUseCase.rename(reportId, newTitle).fold(
                onSuccess = {
                    _uiState.update { state ->
                        state.copy(
                            activeDialog = HistoryDialog.None,
                            activeReport = if (state.activeReport?.id == reportId) {
                                state.activeReport.copy(title = newTitle.trim())
                            } else {
                                state.activeReport
                            },
                            infoMessage = "Report renamed.",
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(errorMessage = err.message ?: "Unable to rename report.")
                    }
                },
            )
        }
    }

    fun toggleSelection(reportId: Long) {
        _uiState.update { state ->
            val updated = state.selectedIds.toMutableSet()
            if (!updated.add(reportId)) updated.remove(reportId)
            state.copy(
                selectedIds = updated,
                isSelectionMode = updated.isNotEmpty(),
            )
        }
    }

    fun selectAllVisible() {
        _uiState.update { state ->
            val ids = state.filteredReports.map { it.id }.toSet()
            state.copy(
                selectedIds = ids,
                isSelectionMode = ids.isNotEmpty(),
            )
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet(), isSelectionMode = false) }
    }

    fun requestDeleteOne(report: SavedHistoryReport) {
        _uiState.update {
            it.copy(activeDialog = HistoryDialog.DeleteOne(report.id, report.title))
        }
    }

    fun requestDeleteSelected() {
        val count = _uiState.value.selectedIds.size
        if (count == 0) return
        _uiState.update { it.copy(activeDialog = HistoryDialog.DeleteSelected(count)) }
    }

    fun requestDeleteAll() {
        if (_uiState.value.allReports.isEmpty()) return
        _uiState.update { it.copy(activeDialog = HistoryDialog.DeleteAll) }
    }

    fun confirmDeleteOne(reportId: Long) {
        viewModelScope.launch {
            deleteUseCase.deleteOne(reportId)
            _uiState.update { state ->
                state.copy(
                    activeDialog = HistoryDialog.None,
                    activeReport = if (state.activeReport?.id == reportId) null else state.activeReport,
                    activeReportBitmap = if (state.activeReport?.id == reportId) null else state.activeReportBitmap,
                    infoMessage = "Report deleted.",
                )
            }
        }
    }

    fun confirmDeleteSelected() {
        val ids = _uiState.value.selectedIds.toList()
        viewModelScope.launch {
            deleteUseCase.deleteSelected(ids)
            _uiState.update { state ->
                val clearActive = state.activeReport?.id in ids
                state.copy(
                    activeDialog = HistoryDialog.None,
                    selectedIds = emptySet(),
                    isSelectionMode = false,
                    activeReport = if (clearActive) null else state.activeReport,
                    activeReportBitmap = if (clearActive) null else state.activeReportBitmap,
                    infoMessage = "Deleted ${ids.size} report(s).",
                )
            }
        }
    }

    fun confirmDeleteAll() {
        viewModelScope.launch {
            deleteUseCase.deleteAll()
            thumbnailCache.evictAll()
            _uiState.update {
                it.copy(
                    activeDialog = HistoryDialog.None,
                    selectedIds = emptySet(),
                    isSelectionMode = false,
                    activeReport = null,
                    activeReportBitmap = null,
                    thumbnails = emptyMap(),
                    infoMessage = "All saved reports deleted.",
                )
            }
        }
    }

    fun prepareExport(
        format: ExportFormat,
        liveTitle: String,
        imageMetadata: SelectedImageMetadata?,
        response: ParsedAiResponse?,
        ocrOutput: OcrAnalysisOutput?,
        editedDialogues: Map<String, String>,
        modelIdentifier: String?,
    ) {
        val saved = _uiState.value.activeReport
        val content = if (saved != null) {
            exportUseCase.export(saved, format)
        } else {
            exportUseCase.exportLiveSession(
                title = liveTitle,
                imageName = imageMetadata?.fileName ?: "image",
                imageWidth = imageMetadata?.widthPx,
                imageHeight = imageMetadata?.heightPx,
                imageSizeBytes = imageMetadata?.sizeBytes,
                modelIdentifier = modelIdentifier,
                response = response,
                ocrOutput = ocrOutput,
                editedDialogues = editedDialogues,
                format = format,
            )
        }
        val title = saved?.title ?: liveTitle
        _uiState.update {
            it.copy(
                pendingExport = PendingExportDocument(
                    format = format,
                    suggestedFileName = exportUseCase.buildSuggestedFileName(title, format),
                    content = content,
                ),
            )
        }
    }

    fun writeExportToUri(uri: Uri?, content: String, format: ExportFormat) {
        _uiState.update { it.copy(pendingExport = null) }
        if (uri == null) {
            _uiState.update { it.copy(infoMessage = "Export cancelled.") }
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(content.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: throw IllegalStateException("Unable to open destination file.")
                }
            }
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(infoMessage = "Exported ${format.extension.uppercase()} report.") }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: "Export failed.") }
                },
            )
        }
    }

    fun clearPendingExport() {
        _uiState.update { it.copy(pendingExport = null) }
    }

    fun prepareShare(
        liveTitle: String,
        imageMetadata: SelectedImageMetadata?,
        response: ParsedAiResponse?,
        ocrOutput: OcrAnalysisOutput?,
        editedDialogues: Map<String, String>,
        modelIdentifier: String?,
    ) {
        val saved = _uiState.value.activeReport
        val text = if (saved != null) {
            exportUseCase.export(saved, ExportFormat.TXT)
        } else {
            exportUseCase.exportLiveSession(
                title = liveTitle,
                imageName = imageMetadata?.fileName ?: "image",
                imageWidth = imageMetadata?.widthPx,
                imageHeight = imageMetadata?.heightPx,
                imageSizeBytes = imageMetadata?.sizeBytes,
                modelIdentifier = modelIdentifier,
                response = response,
                ocrOutput = ocrOutput,
                editedDialogues = editedDialogues,
                format = ExportFormat.TXT,
            )
        }
        _uiState.update { it.copy(pendingShareText = text) }
    }

    fun consumePendingShare() {
        _uiState.update { it.copy(pendingShareText = null) }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(activeDialog = HistoryDialog.None) }
    }

    fun consumeInfoMessage() {
        _uiState.update { it.copy(infoMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    companion object {
        private const val MAX_CACHED_THUMBNAILS = 48
        private const val THUMBNAIL_MAX_DIM = 256
        private const val PREVIEW_MAX_DIM = 1280
    }
}
