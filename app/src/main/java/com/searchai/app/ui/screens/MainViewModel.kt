package com.searchai.app.ui.screens

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.searchai.app.ai.engine.LocalEngineStatus
import com.searchai.app.ui.navigation.SearchAiRoute
import com.searchai.app.ui.state.AnalysisStageItem
import com.searchai.app.ui.state.AppearanceMode
import com.searchai.app.ui.state.HistoryEntryUi
import com.searchai.app.ui.state.ReportSectionKey
import com.searchai.app.ui.state.SearchAiCatalog
import com.searchai.app.ui.state.SearchAiDialog
import com.searchai.app.ui.state.StageStatus
import com.searchai.app.ui.state.UploadUiState
import com.searchai.app.utils.AppConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Shared frontend UI state for Search AI.
 *
 * Preserves [appName] and [localEngineStatus] defaults from Step 1.
 * Contains no fake AI outputs or fabricated model state.
 */
@Immutable
data class MainUiState(
    val appName: String = AppConstants.APP_NAME,
    val appVersion: String = "0.1.0",
    val localEngineStatus: LocalEngineStatus = LocalEngineStatus.NOT_INITIALIZED,
    val selectedRoute: String = SearchAiRoute.HOME,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null,
    val uploadState: UploadUiState = UploadUiState(),
    val analysisStages: List<AnalysisStageItem> = SearchAiCatalog.defaultAnalysisStages,
    val analysisProgress: Float = 0f,
    val expandedReportSections: Set<ReportSectionKey> = setOf(ReportSectionKey.IMAGE_OVERVIEW),
    val historyItems: List<HistoryEntryUi> = emptyList(),
    val historySearchQuery: String = "",
    val extractedOcrText: String = "",
    val detectedOcrLanguage: String = "Not analysed yet",
    val appearanceMode: AppearanceMode = AppearanceMode.DARK,
    val selectedLanguage: String = "English",
    val hapticsEnabled: Boolean = true,
    val activeDialog: SearchAiDialog = SearchAiDialog.None,
) {
    val filteredHistoryItems: List<HistoryEntryUi>
        get() = if (historySearchQuery.isBlank()) {
            historyItems
        } else {
            val query = historySearchQuery.trim()
            historyItems.filter {
                it.fileName.contains(query, ignoreCase = true) ||
                    it.summary.contains(query, ignoreCase = true)
            }
        }

    val currentActiveStage: AnalysisStageItem?
        get() = analysisStages.firstOrNull { it.status == StageStatus.ACTIVE }
}

/**
 * Frontend state holder managing navigation selection, expandable report sections,
 * search filtering, settings preferences, dialogs, and honest status notices.
 */
class MainViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    fun onRouteChanged(route: String) {
        _uiState.update { it.copy(selectedRoute = route) }
    }

    fun toggleReportSection(section: ReportSectionKey) {
        _uiState.update { state ->
            val updated = state.expandedReportSections.toMutableSet()
            if (!updated.add(section)) {
                updated.remove(section)
            }
            state.copy(expandedReportSections = updated)
        }
    }

    fun expandAllReportSections() {
        _uiState.update { it.copy(expandedReportSections = ReportSectionKey.entries.toSet()) }
    }

    fun collapseAllReportSections() {
        _uiState.update { it.copy(expandedReportSections = emptySet()) }
    }

    fun onHistorySearchQueryChanged(query: String) {
        _uiState.update { it.copy(historySearchQuery = query) }
    }

    fun onRemoveSelectedImage() {
        _uiState.update {
            it.copy(
                uploadState = UploadUiState(),
                snackbarMessage = "Selection cleared.",
            )
        }
    }

    fun onPickerDeferredNotice(sourceLabel: String) {
        _uiState.update {
            it.copy(
                snackbarMessage = "$sourceLabel integration will be connected in a future phase.",
            )
        }
    }

    fun onFeatureDeferredNotice(featureLabel: String) {
        _uiState.update {
            it.copy(
                snackbarMessage = "$featureLabel will be available once the local AI engine is integrated.",
            )
        }
    }

    fun onCycleAppearance() {
        val modes = AppearanceMode.entries
        _uiState.update { state ->
            val nextIndex = (modes.indexOf(state.appearanceMode) + 1) % modes.size
            state.copy(appearanceMode = modes[nextIndex])
        }
    }

    fun onToggleHaptics(enabled: Boolean) {
        _uiState.update { it.copy(hapticsEnabled = enabled) }
    }

    fun onCycleLanguage() {
        val options = listOf("English", "Hindi", "Spanish")
        _uiState.update { state ->
            val nextIndex = (options.indexOf(state.selectedLanguage) + 1) % options.size
            state.copy(selectedLanguage = options[nextIndex])
        }
    }

    fun requestClearHistoryDialog() {
        _uiState.update { it.copy(activeDialog = SearchAiDialog.ClearHistory) }
    }

    fun requestDeleteHistoryItemDialog(item: HistoryEntryUi) {
        _uiState.update {
            it.copy(
                activeDialog = SearchAiDialog.DeleteHistoryItem(
                    itemId = item.id,
                    fileName = item.fileName,
                ),
            )
        }
    }

    fun showInfoDialog(title: String, message: String) {
        _uiState.update { it.copy(activeDialog = SearchAiDialog.Info(title, message)) }
    }

    fun dismissDialog() {
        _uiState.update { it.copy(activeDialog = SearchAiDialog.None) }
    }

    fun confirmClearHistory() {
        _uiState.update {
            it.copy(
                historyItems = emptyList(),
                historySearchQuery = "",
                activeDialog = SearchAiDialog.None,
                snackbarMessage = "Analysis history cleared.",
            )
        }
    }

    fun confirmDeleteHistoryItem(itemId: Long) {
        _uiState.update { state ->
            state.copy(
                historyItems = state.historyItems.filterNot { it.id == itemId },
                activeDialog = SearchAiDialog.None,
                snackbarMessage = "Entry removed.",
            )
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun consumeSnackbarMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }
}
