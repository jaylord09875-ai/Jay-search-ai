package com.searchai.app.ui.navigation

/**
 * Strongly defined Navigation Compose routes for Search AI.
 */
object SearchAiRoute {
    const val HOME = "home"
    const val UPLOAD = "upload"
    const val ANALYSIS = "analysis"
    const val RESULTS = "results"
    const val OBJECT_DETAILS = "object_details"
    const val CHARACTER_DETAILS = "character_details"
    const val COLOUR_ANALYSIS = "colour_analysis"
    const val OCR_RESULTS = "ocr_results"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val MODEL_MANAGEMENT = "model_management"
    const val MULTI_IMAGE = "multi_image"
    const val BATCH_REPORT = "batch_report"

    val bottomBarRoutes: Set<String> = setOf(HOME, HISTORY, SETTINGS)

    val allRoutes: List<String> = listOf(
        HOME,
        UPLOAD,
        ANALYSIS,
        RESULTS,
        OBJECT_DETAILS,
        CHARACTER_DETAILS,
        COLOUR_ANALYSIS,
        OCR_RESULTS,
        HISTORY,
        SETTINGS,
        MODEL_MANAGEMENT,
        MULTI_IMAGE,
        BATCH_REPORT,
    )
}
