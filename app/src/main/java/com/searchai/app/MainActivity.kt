package com.searchai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.searchai.app.ui.navigation.SearchAiAppShell
import com.searchai.app.ui.screens.MainViewModel
import com.searchai.app.ui.state.AppearanceMode
import com.searchai.app.ui.theme.SearchAiTheme

/**
 * Single-activity Compose host for Search AI.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val mainViewModel: MainViewModel = viewModel()
            val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
            val useDarkTheme = when (uiState.appearanceMode) {
                AppearanceMode.DARK -> true
                AppearanceMode.LIGHT -> false
                AppearanceMode.SYSTEM -> isSystemInDarkTheme()
            }

            SearchAiTheme(darkTheme = useDarkTheme) {
                SearchAiAppShell(viewModel = mainViewModel)
            }
        }
    }
}
