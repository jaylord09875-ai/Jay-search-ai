package com.searchai.app

import com.searchai.app.ai.analysis.AnalysisRequest
import com.searchai.app.ai.engine.ExecutionBackend
import com.searchai.app.ai.engine.LocalEngineStatus
import com.searchai.app.ai.engine.ModelConfiguration
import com.searchai.app.ui.screens.MainUiState
import com.searchai.app.utils.AppConstants
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FoundationContractTest {
    @Test
    fun mainUiState_defaultsToUninitializedEngine() {
        val state = MainUiState()
        assertEquals(AppConstants.APP_NAME, state.appName)
        assertEquals(LocalEngineStatus.NOT_INITIALIZED, state.localEngineStatus)
    }

    @Test
    fun modelConfiguration_serializesCleanly() {
        val config = ModelConfiguration(
            modelId = "gemma-4-e2b-placeholder",
            modelDisplayName = AppConstants.TARGET_LOCAL_MODEL_NAME,
            preferredBackend = ExecutionBackend.AUTO,
        )
        val encoded = Json.encodeToString(config)
        val decoded = Json.decodeFromString<ModelConfiguration>(encoded)
        assertEquals(config, decoded)
    }

    @Test
    fun analysisRequest_serializesCleanly() {
        val request = AnalysisRequest(
            requestId = "req-1",
            imageUri = "content://placeholder/image.png",
            requestedAtEpochMs = 0L,
        )
        val encoded = Json.encodeToString(request)
        assertTrue(encoded.contains("req-1"))
    }
}
