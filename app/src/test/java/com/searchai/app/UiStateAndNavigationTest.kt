package com.searchai.app

import com.searchai.app.ai.engine.LocalEngineStatus
import com.searchai.app.ui.navigation.SearchAiRoute
import com.searchai.app.ui.screens.MainViewModel
import com.searchai.app.ui.state.AppearanceMode
import com.searchai.app.ui.state.ReportSectionKey
import com.searchai.app.ui.state.SearchAiCatalog
import com.searchai.app.ui.state.SearchAiDialog
import com.searchai.app.ui.state.StageStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiStateAndNavigationTest {
    @Test
    fun navigationRoutes_containsAllTenRequiredDestinations() {
        val expected = setOf(
            "home",
            "upload",
            "analysis",
            "results",
            "object_details",
            "character_details",
            "colour_analysis",
            "ocr_results",
            "history",
            "settings",
            "model_management",
            "multi_image",
            "batch_report",
        )
        assertEquals(expected, SearchAiRoute.allRoutes.toSet())
        assertEquals(setOf("home", "history", "settings"), SearchAiRoute.bottomBarRoutes)
    }

    @Test
    fun catalog_hasEightCategoriesAndNinePendingStages() {
        assertEquals(8, SearchAiCatalog.categories.size)
        assertTrue(SearchAiCatalog.categories.all { it.destinationRoute in SearchAiRoute.allRoutes })

        assertEquals(9, SearchAiCatalog.defaultAnalysisStages.size)
        assertTrue(SearchAiCatalog.defaultAnalysisStages.all { it.status == StageStatus.PENDING })
    }

    @Test
    fun viewModel_togglesExpandAndCollapseReportSections() {
        val viewModel = MainViewModel()
        val initial = viewModel.uiState.value.expandedReportSections
        assertTrue(ReportSectionKey.IMAGE_OVERVIEW in initial)

        viewModel.toggleReportSection(ReportSectionKey.OBJECTS_AND_SCENE)
        assertTrue(ReportSectionKey.OBJECTS_AND_SCENE in viewModel.uiState.value.expandedReportSections)

        viewModel.toggleReportSection(ReportSectionKey.OBJECTS_AND_SCENE)
        assertFalse(ReportSectionKey.OBJECTS_AND_SCENE in viewModel.uiState.value.expandedReportSections)

        viewModel.expandAllReportSections()
        assertEquals(ReportSectionKey.entries.size, viewModel.uiState.value.expandedReportSections.size)

        viewModel.collapseAllReportSections()
        assertTrue(viewModel.uiState.value.expandedReportSections.isEmpty())
    }

    @Test
    fun viewModel_defaultsToHonestDarkUninitializedStateAndDialogsWork() {
        val viewModel = MainViewModel()
        val state = viewModel.uiState.value
        assertEquals(AppearanceMode.DARK, state.appearanceMode)
        assertEquals(LocalEngineStatus.NOT_INITIALIZED, state.localEngineStatus)
        assertTrue(state.historyItems.isEmpty())
        assertEquals(0f, state.analysisProgress, 0.0001f)

        viewModel.requestClearHistoryDialog()
        assertEquals(SearchAiDialog.ClearHistory, viewModel.uiState.value.activeDialog)
        viewModel.dismissDialog()
        assertEquals(SearchAiDialog.None, viewModel.uiState.value.activeDialog)

        viewModel.onCycleAppearance()
        assertEquals(AppearanceMode.SYSTEM, viewModel.uiState.value.appearanceMode)
    }

    @Test
    fun viewModel_historySearchUpdatesCleanly() {
        val viewModel = MainViewModel()
        viewModel.onHistorySearchQueryChanged("sunset")
        assertEquals("sunset", viewModel.uiState.value.historySearchQuery)
        assertTrue(viewModel.uiState.value.filteredHistoryItems.isEmpty())
    }
}
