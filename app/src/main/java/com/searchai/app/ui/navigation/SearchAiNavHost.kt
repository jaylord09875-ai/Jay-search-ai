package com.searchai.app.ui.navigation

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.searchai.app.ai.analysis.DialogueEntry
import com.searchai.app.ai.analysis.ParsedAiResponse
import com.searchai.app.data.image.ImageSource
import com.searchai.app.data.image.SelectedImageMetadata
import com.searchai.app.domain.model.ExportFormat
import com.searchai.app.ui.components.BottomNavigationBar
import com.searchai.app.ui.components.ConfirmationDialog
import com.searchai.app.ui.components.RenameReportDialog
import com.searchai.app.ui.components.SaveReportDialog
import com.searchai.app.ui.screens.AnalysisProgressScreen
import com.searchai.app.ui.screens.AnalysisResultsScreen
import com.searchai.app.ui.screens.BatchReportScreen
import com.searchai.app.ui.screens.CharacterDetailsScreen
import com.searchai.app.ui.screens.ColourAnalysisScreen
import com.searchai.app.ui.screens.HistoryDialog
import com.searchai.app.ui.screens.HistoryScreen
import com.searchai.app.ui.screens.HistoryViewModel
import com.searchai.app.ui.screens.HomeScreen
import com.searchai.app.ui.screens.ImageUploadUiModel
import com.searchai.app.ui.screens.ImageUploadViewModel
import com.searchai.app.ui.screens.LocalAiViewModel
import com.searchai.app.ui.screens.MainViewModel
import com.searchai.app.ui.screens.ModelManagementScreen
import com.searchai.app.ui.screens.MultiImageScreen
import com.searchai.app.ui.screens.MultiImageViewModel
import com.searchai.app.ui.screens.ObjectDetailsScreen
import com.searchai.app.ui.screens.OcrResultsScreen
import com.searchai.app.ui.screens.PendingBatchExport
import com.searchai.app.ui.screens.PendingExportDocument
import com.searchai.app.ui.screens.SettingsScreen
import com.searchai.app.ui.screens.UploadScreen
import com.searchai.app.ui.state.SearchAiDialog

/**
 * Root navigation shell hosting all Search AI destinations, bottom bar, dialogs, and snackbars.
 */
@Composable
fun SearchAiAppShell(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier,
    imageUploadViewModel: ImageUploadViewModel = viewModel(),
    localAiViewModel: LocalAiViewModel = viewModel(),
    historyViewModel: HistoryViewModel = viewModel(),
    multiImageViewModel: MultiImageViewModel = viewModel(),
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: SearchAiRoute.HOME
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val uploadUiState by imageUploadViewModel.uiState.collectAsStateWithLifecycle()
    val localAiState by localAiViewModel.uiState.collectAsStateWithLifecycle()
    val historyState by historyViewModel.uiState.collectAsStateWithLifecycle()
    val multiImageState by multiImageViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // Isolated editing state for reopened saved reports so live AI session state is untouched.
    var editingSavedDialogue by remember { mutableStateOf<DialogueEntry?>(null) }
    var activeExportDoc by remember { mutableStateOf<PendingExportDocument?>(null) }
    var activeBatchExport by remember { mutableStateOf<PendingBatchExport?>(null) }

    val exportTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        val pending = activeExportDoc
        val batchPending = activeBatchExport
        activeExportDoc = null
        activeBatchExport = null
        when {
            pending != null -> historyViewModel.writeExportToUri(uri, pending.content, pending.format)
            batchPending != null -> multiImageViewModel.writeExportToUri(uri, batchPending.content, batchPending.format)
            else -> {
                historyViewModel.clearPendingExport()
                multiImageViewModel.clearPendingExport()
            }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val pending = activeExportDoc
        val batchPending = activeBatchExport
        activeExportDoc = null
        activeBatchExport = null
        when {
            pending != null -> historyViewModel.writeExportToUri(uri, pending.content, pending.format)
            batchPending != null -> multiImageViewModel.writeExportToUri(uri, batchPending.content, batchPending.format)
            else -> {
                historyViewModel.clearPendingExport()
                multiImageViewModel.clearPendingExport()
            }
        }
    }

    LaunchedEffect(historyState.pendingExport) {
        val pending = historyState.pendingExport ?: return@LaunchedEffect
        activeExportDoc = pending
        historyViewModel.clearPendingExport()
        when (pending.format) {
            ExportFormat.TXT -> exportTxtLauncher.launch(pending.suggestedFileName)
            ExportFormat.JSON -> exportJsonLauncher.launch(pending.suggestedFileName)
        }
    }

    LaunchedEffect(multiImageState.pendingExport) {
        val pending = multiImageState.pendingExport ?: return@LaunchedEffect
        activeBatchExport = pending
        multiImageViewModel.clearPendingExport()
        when (pending.format) {
            ExportFormat.TXT -> exportTxtLauncher.launch(pending.suggestedFileName)
            ExportFormat.JSON -> exportJsonLauncher.launch(pending.suggestedFileName)
        }
    }

    LaunchedEffect(historyState.pendingShareText) {
        val shareText = historyState.pendingShareText ?: return@LaunchedEffect
        historyViewModel.consumePendingShare()
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            context.startActivity(Intent.createChooser(sendIntent, "Share Analysis Report"))
        }.onFailure {
            viewModel.showMessage("No app available to share this report.")
        }
    }

    LaunchedEffect(multiImageState.pendingShareText) {
        val shareText = multiImageState.pendingShareText ?: return@LaunchedEffect
        multiImageViewModel.consumePendingShare()
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            context.startActivity(Intent.createChooser(sendIntent, "Share Combined Batch Report"))
        }.onFailure {
            viewModel.showMessage("No app available to share this report.")
        }
    }

    LaunchedEffect(currentRoute) {
        viewModel.onRouteChanged(currentRoute)
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeSnackbarMessage()
    }

    LaunchedEffect(uploadUiState.infoMessage) {
        val message = uploadUiState.infoMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        imageUploadViewModel.consumeInfoMessage()
    }

    LaunchedEffect(localAiState.infoMessage) {
        val message = localAiState.infoMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        localAiViewModel.consumeInfoMessage()
    }

    LaunchedEffect(historyState.infoMessage) {
        val message = historyState.infoMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        historyViewModel.consumeInfoMessage()
    }

    LaunchedEffect(historyState.errorMessage) {
        val message = historyState.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        historyViewModel.clearError()
    }

    LaunchedEffect(multiImageState.infoMessage) {
        val message = multiImageState.infoMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        multiImageViewModel.consumeInfoMessage()
    }

    LaunchedEffect(multiImageState.errorMessage) {
        val message = multiImageState.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        multiImageViewModel.clearError()
    }

    val navigateToTopLevel: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val navigateTo: (String) -> Unit = { route ->
        if (route in SearchAiRoute.bottomBarRoutes) {
            navigateToTopLevel(route)
        } else {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    val activeSavedReport = historyState.activeReport
    val activeSavedResponse = remember(activeSavedReport) {
        activeSavedReport?.let { report ->
            ParsedAiResponse(
                rawText = report.payload.rawAiOutput,
                structured = report.payload.structured,
                isValidJson = report.payload.structured != null,
                parseError = null,
                backendUsed = report.payload.backendUsed,
                inferenceDurationMs = report.payload.inferenceDurationMs,
                visionInputVerified = report.payload.visionInputVerified,
            )
        }
    }
    val activeSavedOcr = remember(activeSavedReport) {
        activeSavedReport?.payload?.ocr?.toOcrOutput()
    }
    val effectiveReportTitle = activeSavedReport?.title
        ?: localAiState.lastImageResponse?.structured?.mainSubject?.takeIf { it.isNotBlank() }
        ?: uploadUiState.metadata?.fileName
        ?: "Untitled Analysis"

    val showBottomBar = currentRoute in SearchAiRoute.bottomBarRoutes

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                BottomNavigationBar(
                    currentRoute = currentRoute,
                    onTabSelected = { tab -> navigateToTopLevel(tab.route) },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = SearchAiRoute.HOME,
            modifier = Modifier.padding(innerPadding),
            enterTransition = { fadeIn(animationSpec = tween(200)) },
            exitTransition = { fadeOut(animationSpec = tween(160)) },
            popEnterTransition = { fadeIn(animationSpec = tween(200)) },
            popExitTransition = { fadeOut(animationSpec = tween(160)) },
        ) {
            composable(SearchAiRoute.HOME) {
                HomeScreen(
                    uiState = uiState.copy(localEngineStatus = localAiState.toLocalEngineStatus()),
                    savedReports = historyState.allReports,
                    thumbnails = historyState.thumbnails,
                    onRequestThumbnail = historyViewModel::requestThumbnail,
                    onOpenSavedReport = { report ->
                        editingSavedDialogue = null
                        historyViewModel.openSavedReport(report.id) {
                            navigateTo(SearchAiRoute.RESULTS)
                        }
                    },
                    onNavigateToRoute = navigateTo,
                )
            }

            composable(SearchAiRoute.UPLOAD) {
                UploadScreen(
                    uploadUiState = uploadUiState,
                    onBackClick = { navController.popBackStack() },
                    onGalleryLaunching = imageUploadViewModel::onGalleryPickerLaunching,
                    onGalleryImagePicked = imageUploadViewModel::onGalleryImagePicked,
                    onPrepareCameraUri = imageUploadViewModel::prepareCameraCaptureUri,
                    onCameraCaptureResult = imageUploadViewModel::onCameraCaptureResult,
                    onCameraUnavailable = imageUploadViewModel::onCameraUnavailable,
                    onPickerError = imageUploadViewModel::onPickerError,
                    onRemoveImageClick = imageUploadViewModel::removeSelectedImage,
                    onContinueClick = {
                        if (uploadUiState.hasValidImage) {
                            editingSavedDialogue = null
                            historyViewModel.clearActiveReport()
                            navigateTo(SearchAiRoute.ANALYSIS)
                        } else {
                            viewModel.showMessage("Please select a valid image before continuing.")
                        }
                    },
                )
            }

            composable(SearchAiRoute.ANALYSIS) {
                AnalysisProgressScreen(
                    uiState = uiState,
                    selectedImage = uploadUiState,
                    localAiState = localAiState,
                    onBackClick = { navController.popBackStack() },
                    onViewReportTemplateClick = { navigateTo(SearchAiRoute.RESULTS) },
                    onOpenModelManagement = { navigateTo(SearchAiRoute.MODEL_MANAGEMENT) },
                    onLoadModel = localAiViewModel::loadModel,
                    onSelectAnalysisMode = localAiViewModel::setAnalysisMode,
                    onRunImageAnalysis = {
                        editingSavedDialogue = null
                        historyViewModel.clearActiveReport()
                        localAiViewModel.runSelectedAnalysisPipeline(uploadUiState.processingFilePath)
                    },
                    onRunLocalOcr = {
                        editingSavedDialogue = null
                        historyViewModel.clearActiveReport()
                        localAiViewModel.runLocalOcr(uploadUiState.processingFilePath)
                    },
                    onCancelInference = localAiViewModel::cancelInference,
                )
            }

            composable(SearchAiRoute.RESULTS) {
                val isViewingSaved = activeSavedReport != null
                AnalysisResultsScreen(
                    uiState = uiState,
                    selectedImage = uploadUiState,
                    savedReport = activeSavedReport,
                    savedReportBitmap = historyState.activeReportBitmap,
                    realResponse = if (isViewingSaved) activeSavedResponse else localAiState.lastImageResponse,
                    ocrOutput = if (isViewingSaved) activeSavedOcr else localAiState.ocrOutput,
                    isRunningOcr = if (isViewingSaved) false else localAiState.isRunningOcr,
                    ocrErrorMessage = if (isViewingSaved) null else localAiState.ocrErrorMessage,
                    editedDialogues = if (isViewingSaved) {
                        historyState.activeReportEditedDialogues
                    } else {
                        localAiState.editedDialogues
                    },
                    editingDialogue = if (isViewingSaved) editingSavedDialogue else localAiState.editingDialogue,
                    // Opening a saved report never triggers AI inference or overwrites it with an unrelated live upload.
                    isModelReady = !isViewingSaved && localAiState.isModelReady,
                    isRunningInference = !isViewingSaved && localAiState.isRunningInference,
                    onBackClick = {
                        editingSavedDialogue = null
                        navController.popBackStack()
                    },
                    onToggleSection = viewModel::toggleReportSection,
                    onExpandAll = viewModel::expandAllReportSections,
                    onCollapseAll = viewModel::collapseAllReportSections,
                    onSaveReportClick = {
                        historyViewModel.openSaveDialog(
                            suggestedTitle = effectiveReportTitle,
                            existingReportId = activeSavedReport?.id,
                        )
                    },
                    onExportTxtClick = {
                        historyViewModel.prepareExport(
                            format = ExportFormat.TXT,
                            liveTitle = effectiveReportTitle,
                            imageMetadata = uploadUiState.metadata,
                            response = localAiState.lastImageResponse,
                            ocrOutput = localAiState.ocrOutput,
                            editedDialogues = localAiState.editedDialogues,
                            modelIdentifier = localAiState.modelName,
                        )
                    },
                    onExportJsonClick = {
                        historyViewModel.prepareExport(
                            format = ExportFormat.JSON,
                            liveTitle = effectiveReportTitle,
                            imageMetadata = uploadUiState.metadata,
                            response = localAiState.lastImageResponse,
                            ocrOutput = localAiState.ocrOutput,
                            editedDialogues = localAiState.editedDialogues,
                            modelIdentifier = localAiState.modelName,
                        )
                    },
                    onShareClick = {
                        historyViewModel.prepareShare(
                            liveTitle = effectiveReportTitle,
                            imageMetadata = uploadUiState.metadata,
                            response = localAiState.lastImageResponse,
                            ocrOutput = localAiState.ocrOutput,
                            editedDialogues = localAiState.editedDialogues,
                            modelIdentifier = localAiState.modelName,
                        )
                    },
                    onExportClick = {
                        historyViewModel.prepareExport(
                            format = ExportFormat.JSON,
                            liveTitle = effectiveReportTitle,
                            imageMetadata = uploadUiState.metadata,
                            response = localAiState.lastImageResponse,
                            ocrOutput = localAiState.ocrOutput,
                            editedDialogues = localAiState.editedDialogues,
                            modelIdentifier = localAiState.modelName,
                        )
                    },
                    onToggleFavouriteClick = {
                        activeSavedReport?.let(historyViewModel::toggleFavourite)
                    },
                    onRenameReportClick = {
                        activeSavedReport?.let(historyViewModel::openRenameDialog)
                    },
                    onRunLocalOcr = {
                        if (!isViewingSaved) localAiViewModel.runLocalOcr(uploadUiState.processingFilePath)
                    },
                    onRunCharacterAnalysis = {
                        if (!isViewingSaved) localAiViewModel.runCharacterAnalysis(uploadUiState.processingFilePath)
                    },
                    onRunEmotionAnalysis = {
                        if (!isViewingSaved) localAiViewModel.runEmotionAnalysis(uploadUiState.processingFilePath)
                    },
                    onRunDialogueExtraction = {
                        if (!isViewingSaved) localAiViewModel.runDialogueExtraction(uploadUiState.processingFilePath)
                    },
                    onEditDialogueClick = { entry ->
                        if (isViewingSaved) {
                            editingSavedDialogue = entry
                        } else {
                            localAiViewModel.startEditingDialogue(entry)
                        }
                    },
                    onSaveDialogueEdit = { dialogueId, updatedText ->
                        if (isViewingSaved) {
                            editingSavedDialogue = null
                            historyViewModel.saveEditedDialogueForActiveReport(dialogueId, updatedText)
                        } else {
                            localAiViewModel.saveDialogueEdit(dialogueId, updatedText)
                        }
                    },
                    onCancelDialogueEdit = {
                        if (isViewingSaved) {
                            editingSavedDialogue = null
                        } else {
                            localAiViewModel.cancelEditingDialogue()
                        }
                    },
                    onRevertDialogueEdit = { dialogueId ->
                        if (isViewingSaved) {
                            historyViewModel.revertDialogueEditForActiveReport(dialogueId)
                        } else {
                            localAiViewModel.revertDialogueEdit(dialogueId)
                        }
                    },
                    onNotifyCopied = localAiViewModel::notifyCopied,
                    onNavigateToRoute = navigateTo,
                )
            }

            composable(SearchAiRoute.OBJECT_DETAILS) {
                ObjectDetailsScreen(
                    onBackClick = { navController.popBackStack() },
                )
            }

            composable(SearchAiRoute.CHARACTER_DETAILS) {
                val savedCharacters = activeSavedReport?.payload?.structured?.characters
                val characterPreviewModel = remember(activeSavedReport, historyState.activeReportBitmap, uploadUiState) {
                    if (activeSavedReport != null) {
                        ImageUploadUiModel(
                            previewBitmap = historyState.activeReportBitmap,
                            metadata = SelectedImageMetadata(
                                uriString = activeSavedReport.imageUri,
                                fileName = activeSavedReport.imageName,
                                mimeType = activeSavedReport.payload.mimeType,
                                formatLabel = activeSavedReport.payload.formatLabel,
                                sizeBytes = activeSavedReport.imageSize,
                                widthPx = activeSavedReport.imageWidth,
                                heightPx = activeSavedReport.imageHeight,
                                orientationDegrees = activeSavedReport.payload.orientationDegrees,
                                source = ImageSource.GALLERY,
                            ),
                        )
                    } else {
                        uploadUiState
                    }
                }
                CharacterDetailsScreen(
                    onBackClick = { navController.popBackStack() },
                    characters = savedCharacters ?: localAiState.lastImageResponse?.structured?.characters.orEmpty(),
                    selectedImage = characterPreviewModel,
                    onNotifyCopied = localAiViewModel::notifyCopied,
                )
            }

            composable(SearchAiRoute.COLOUR_ANALYSIS) {
                ColourAnalysisScreen(
                    onBackClick = { navController.popBackStack() },
                    onMessage = viewModel::showMessage,
                )
            }

            composable(SearchAiRoute.OCR_RESULTS) {
                val isViewingSaved = activeSavedReport != null
                OcrResultsScreen(
                    uiState = uiState,
                    ocrOutput = if (isViewingSaved) activeSavedOcr else localAiState.ocrOutput,
                    isRunningOcr = if (isViewingSaved) false else localAiState.isRunningOcr,
                    ocrErrorMessage = if (isViewingSaved) null else localAiState.ocrErrorMessage,
                    hasValidImage = !isViewingSaved && uploadUiState.hasValidImage,
                    onRunLocalOcr = {
                        if (!isViewingSaved) localAiViewModel.runLocalOcr(uploadUiState.processingFilePath)
                    },
                    onBackClick = { navController.popBackStack() },
                    onMessage = viewModel::showMessage,
                )
            }

            composable(SearchAiRoute.HISTORY) {
                HistoryScreen(
                    historyState = historyState,
                    onSearchQueryChanged = historyViewModel::onSearchQueryChanged,
                    onFilterSelected = historyViewModel::onFilterSelected,
                    onViewReportClick = { report ->
                        editingSavedDialogue = null
                        historyViewModel.openSavedReport(report.id) {
                            navigateTo(SearchAiRoute.RESULTS)
                        }
                    },
                    onToggleFavourite = historyViewModel::toggleFavourite,
                    onRenameClick = historyViewModel::openRenameDialog,
                    onDeleteItemClick = historyViewModel::requestDeleteOne,
                    onToggleSelect = historyViewModel::toggleSelection,
                    onSelectAll = historyViewModel::selectAllVisible,
                    onClearSelection = historyViewModel::clearSelection,
                    onDeleteSelectedClick = historyViewModel::requestDeleteSelected,
                    onDeleteAllClick = historyViewModel::requestDeleteAll,
                    onRequestThumbnail = historyViewModel::requestThumbnail,
                    savedBatchReports = multiImageState.savedBatchReports,
                    onOpenBatchReport = { batch ->
                        multiImageViewModel.openSavedBatchReport(batch.id) {
                            navigateTo(SearchAiRoute.BATCH_REPORT)
                        }
                    },
                    onDeleteBatchReport = multiImageViewModel::requestDeleteBatch,
                )
            }

            composable(SearchAiRoute.SETTINGS) {
                val uniqueImagesCount = remember(historyState.allReports) {
                    historyState.allReports.mapNotNull { it.managedImagePath.takeIf(String::isNotBlank) }.distinct().size
                }
                SettingsScreen(
                    uiState = uiState,
                    localAiState = localAiState,
                    savedReportsCount = historyState.allReports.size,
                    cachedImagesCount = uniqueImagesCount,
                    onCycleAppearance = viewModel::onCycleAppearance,
                    onCycleLanguage = viewModel::onCycleLanguage,
                    onToggleHaptics = viewModel::onToggleHaptics,
                    onOpenHistory = { navigateToTopLevel(SearchAiRoute.HISTORY) },
                    onClearHistoryClick = historyViewModel::requestDeleteAll,
                    onShowInfoDialog = viewModel::showInfoDialog,
                    onOpenModelManagement = { navigateTo(SearchAiRoute.MODEL_MANAGEMENT) },
                )
            }

            composable(SearchAiRoute.MODEL_MANAGEMENT) {
                ModelManagementScreen(
                    localAiState = localAiState,
                    onBackClick = { navController.popBackStack() },
                    onRefreshClick = localAiViewModel::refreshEnvironmentStatus,
                    onRequestDownload = localAiViewModel::requestDownloadConfirmation,
                    onPauseDownload = localAiViewModel::pauseDownload,
                    onVerifyModel = localAiViewModel::verifyInstalledModel,
                    onLoadModel = localAiViewModel::loadModel,
                    onUnloadModel = localAiViewModel::unloadModel,
                    onRequestDelete = localAiViewModel::requestDeleteConfirmation,
                    onSelectBackend = localAiViewModel::setPreferredBackend,
                    onRunTextTest = { localAiViewModel.runTextTest() },
                    onCancelInference = localAiViewModel::cancelInference,
                    onConfirmDownload = localAiViewModel::startOrResumeDownload,
                    onConfirmDelete = localAiViewModel::confirmDeleteModel,
                    onDismissDialog = localAiViewModel::dismissConfirmDialog,
                )
            }

            composable(SearchAiRoute.MULTI_IMAGE) {
                MultiImageScreen(
                    state = multiImageState,
                    localAiState = localAiState,
                    onBackClick = { navController.popBackStack() },
                    onMultipleImagesPicked = multiImageViewModel::onMultipleImagesPicked,
                    onRequestReplaceImage = multiImageViewModel::requestReplaceImage,
                    onReplaceImagePicked = multiImageViewModel::onReplaceImagePicked,
                    onRemoveImage = multiImageViewModel::removeImage,
                    onClearSelection = multiImageViewModel::clearSelection,
                    onSelectAnalysisMode = localAiViewModel::setAnalysisMode,
                    onStartBatchClick = {
                        multiImageViewModel.startOrResumeBatch(
                            mode = localAiState.analysisMode,
                            modelIdentifier = localAiState.modelName,
                            analyzeSingle = { path, mode ->
                                localAiViewModel.analyzeSingleImageForBatch(path, mode)
                            },
                            resumePendingOnly = false,
                        )
                    },
                    onResumeBatchClick = {
                        multiImageViewModel.startOrResumeBatch(
                            mode = localAiState.analysisMode,
                            modelIdentifier = localAiState.modelName,
                            analyzeSingle = { path, mode ->
                                localAiViewModel.analyzeSingleImageForBatch(path, mode)
                            },
                            resumePendingOnly = true,
                        )
                    },
                    onCancelBatchClick = multiImageViewModel::cancelBatch,
                    onCompareImagesClick = {
                        multiImageViewModel.openActiveComparison {
                            navigateTo(SearchAiRoute.BATCH_REPORT)
                        }
                    },
                    onLoadModelClick = localAiViewModel::loadModel,
                    onOpenModelManagement = { navigateTo(SearchAiRoute.MODEL_MANAGEMENT) },
                    onRequestThumbnail = multiImageViewModel::requestThumbnail,
                    onPickerError = multiImageViewModel::notifyMessage,
                )
            }

            composable(SearchAiRoute.BATCH_REPORT) {
                BatchReportScreen(
                    report = multiImageState.activeReport,
                    activeTab = multiImageState.activeTab,
                    thumbnails = multiImageState.thumbnails,
                    onBackClick = { navController.popBackStack() },
                    onSelectTab = multiImageViewModel::setActiveTab,
                    onSaveClick = multiImageViewModel::saveActiveReportToHistory,
                    onExportClick = multiImageViewModel::prepareExport,
                    onShareClick = multiImageViewModel::prepareShare,
                    onRequestThumbnail = multiImageViewModel::requestThumbnail,
                    onNotifyCopied = multiImageViewModel::notifyMessage,
                )
            }
        }
    }

    // Legacy Step 2 dialog host (info dialogs, etc.)
    when (val dialog = uiState.activeDialog) {
        SearchAiDialog.None -> Unit
        SearchAiDialog.ClearHistory -> {
            ConfirmationDialog(
                title = "Clear Analysis History",
                message = "Remove all locally saved analysis entries? This action cannot be undone.",
                confirmText = "Clear",
                isDestructive = true,
                onConfirm = {
                    viewModel.dismissDialog()
                    historyViewModel.confirmDeleteAll()
                },
                onDismiss = viewModel::dismissDialog,
            )
        }
        is SearchAiDialog.DeleteHistoryItem -> {
            ConfirmationDialog(
                title = "Delete Entry",
                message = "Remove \"${dialog.fileName}\" from your history list?",
                confirmText = "Delete",
                isDestructive = true,
                onConfirm = { viewModel.confirmDeleteHistoryItem(dialog.itemId) },
                onDismiss = viewModel::dismissDialog,
            )
        }
        is SearchAiDialog.Info -> {
            ConfirmationDialog(
                title = dialog.title,
                message = dialog.message,
                confirmText = "OK",
                dismissText = "Close",
                onConfirm = viewModel::dismissDialog,
                onDismiss = viewModel::dismissDialog,
            )
        }
    }

    // Step 6 persistent history dialog host
    when (val hDialog = historyState.activeDialog) {
        HistoryDialog.None -> Unit
        is HistoryDialog.SaveReport -> {
            SaveReportDialog(
                suggestedTitle = hDialog.suggestedTitle,
                existingReportId = hDialog.existingReportId,
                duplicateTitle = hDialog.duplicateTitle,
                onSaveNew = { chosenTitle ->
                    historyViewModel.saveCurrentAnalysis(
                        title = chosenTitle,
                        imageMetadata = if (activeSavedReport != null) null else uploadUiState.metadata,
                        sourceFilePath = activeSavedReport?.managedImagePath ?: uploadUiState.processingFilePath,
                        response = if (activeSavedReport != null) activeSavedResponse else localAiState.lastImageResponse,
                        ocrOutput = if (activeSavedReport != null) activeSavedOcr else localAiState.ocrOutput,
                        editedDialogues = if (activeSavedReport != null) {
                            historyState.activeReportEditedDialogues
                        } else {
                            localAiState.editedDialogues
                        },
                        modelIdentifier = activeSavedReport?.modelIdentifier ?: localAiState.modelName,
                        updateExistingId = null,
                        forceSaveAsNew = hDialog.existingReportId != null,
                    )
                },
                onUpdateExisting = { reportId, chosenTitle ->
                    historyViewModel.saveCurrentAnalysis(
                        title = chosenTitle,
                        imageMetadata = if (activeSavedReport != null) null else uploadUiState.metadata,
                        sourceFilePath = activeSavedReport?.managedImagePath ?: uploadUiState.processingFilePath,
                        response = if (activeSavedReport != null) activeSavedResponse else localAiState.lastImageResponse,
                        ocrOutput = if (activeSavedReport != null) activeSavedOcr else localAiState.ocrOutput,
                        editedDialogues = if (activeSavedReport != null) {
                            historyState.activeReportEditedDialogues
                        } else {
                            localAiState.editedDialogues
                        },
                        modelIdentifier = activeSavedReport?.modelIdentifier ?: localAiState.modelName,
                        updateExistingId = reportId,
                        forceSaveAsNew = false,
                    )
                },
                onDismiss = historyViewModel::dismissDialog,
            )
        }
        is HistoryDialog.RenameReport -> {
            RenameReportDialog(
                currentTitle = hDialog.currentTitle,
                onRename = { updated -> historyViewModel.confirmRename(hDialog.reportId, updated) },
                onDismiss = historyViewModel::dismissDialog,
            )
        }
        is HistoryDialog.DeleteOne -> {
            ConfirmationDialog(
                title = "Delete Report",
                message = "Delete \"${hDialog.title}\"? Its saved image copy is removed only if no other report uses it.",
                confirmText = "Delete",
                isDestructive = true,
                onConfirm = { historyViewModel.confirmDeleteOne(hDialog.reportId) },
                onDismiss = historyViewModel::dismissDialog,
            )
        }
        is HistoryDialog.DeleteSelected -> {
            ConfirmationDialog(
                title = "Delete Selected Reports",
                message = "Delete ${hDialog.count} selected report(s)? Shared saved images remain intact for other reports.",
                confirmText = "Delete",
                isDestructive = true,
                onConfirm = historyViewModel::confirmDeleteSelected,
                onDismiss = historyViewModel::dismissDialog,
            )
        }
        HistoryDialog.DeleteAll -> {
            ConfirmationDialog(
                title = "Delete All Reports",
                message = "Permanently delete all saved analysis reports and their private image copies? This cannot be undone.",
                confirmText = "Delete All",
                isDestructive = true,
                onConfirm = historyViewModel::confirmDeleteAll,
                onDismiss = historyViewModel::dismissDialog,
            )
        }
    }

    // Step 8 batch report delete confirmation dialog
    val deleteBatchId = multiImageState.deleteConfirmBatchId
    if (deleteBatchId != null) {
        ConfirmationDialog(
            title = "Delete Batch Report",
            message = "Delete \"${multiImageState.deleteConfirmBatchTitle ?: "Batch Report"}\"? Individual saved image reports remain intact.",
            confirmText = "Delete",
            isDestructive = true,
            onConfirm = multiImageViewModel::confirmDeleteBatch,
            onDismiss = multiImageViewModel::dismissDeleteDialog,
        )
    }
}
