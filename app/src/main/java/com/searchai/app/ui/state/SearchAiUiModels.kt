package com.searchai.app.ui.state

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.searchai.app.ui.navigation.SearchAiRoute
import com.searchai.app.ui.theme.CategoryArtStyleTint
import com.searchai.app.ui.theme.CategoryCharacterTint
import com.searchai.app.ui.theme.CategoryColourTint
import com.searchai.app.ui.theme.CategoryLightingTint
import com.searchai.app.ui.theme.CategoryObjectTint
import com.searchai.app.ui.theme.CategoryQualityTint
import com.searchai.app.ui.theme.CategorySceneTint
import com.searchai.app.ui.theme.CategoryTextTint

/**
 * Theme appearance preference exposed in Settings.
 */
enum class AppearanceMode(val label: String) {
    DARK("Dark"),
    SYSTEM("System"),
    LIGHT("Light"),
}

/**
 * Analysis categories displayed in the Home screen's two-column grid.
 */
@Immutable
data class AnalysisCategoryItem(
    val id: String,
    val title: String,
    val description: String,
    val accentColor: Color,
    val destinationRoute: String,
)

/**
 * Status of an individual pipeline stage displayed on the Analysis Progress screen.
 */
enum class StageStatus {
    PENDING,
    ACTIVE,
    COMPLETED,
}

/**
 * Stage descriptor for the Analysis Progress UI.
 */
@Immutable
data class AnalysisStageItem(
    val index: Int,
    val title: String,
    val description: String,
    val status: StageStatus = StageStatus.PENDING,
)

/**
 * Report sections displayed on the Analysis Results screen.
 */
enum class ReportSectionKey(
    val title: String,
    val subtitle: String,
) {
    IMAGE_OVERVIEW("Image Overview", "Description, subject, style & composition"),
    OBJECTS_AND_SCENE("Objects & Scene", "Objects, foreground, background & environment"),
    CHARACTER_ANALYSIS("Character Analysis", "Distinguishable characters & appearance"),
    CHARACTER_EMOTIONS("Character Emotions", "Visible expression estimates (AI estimate)"),
    DIALOGUE_EXTRACTION("Dialogue Extraction", "Speech bubbles, captions & subtitles"),
    OCR_RESULTS("OCR Results", "Offline on-device text recognition"),
    COLOURS_AND_LIGHTING("Colours & Lighting", "Dominant palette, lighting & shadows"),
    IMAGE_QUALITY("Image Quality", "Clarity, sharpness, blur & noise"),
}

/**
 * UI representation of a persisted history item (empty until real analyses exist).
 */
@Immutable
data class HistoryEntryUi(
    val id: Long,
    val fileName: String,
    val dateLabel: String,
    val summary: String,
)

/**
 * UI state for the Upload screen. Real Photo Picker / camera integration is deferred to a later phase.
 */
@Immutable
data class UploadUiState(
    val selectedFileName: String? = null,
    val selectedMimeType: String? = null,
    val selectedResolution: String? = null,
    val selectedSizeLabel: String? = null,
) {
    val hasImage: Boolean get() = selectedFileName != null
}

/**
 * Active modal dialog managed by [com.searchai.app.ui.screens.MainViewModel].
 */
sealed interface SearchAiDialog {
    data object None : SearchAiDialog
    data object ClearHistory : SearchAiDialog
    data class DeleteHistoryItem(val itemId: Long, val fileName: String) : SearchAiDialog
    data class Info(val title: String, val message: String) : SearchAiDialog
}

/**
 * Colour swatch slot model used on the Colour Analysis screen.
 */
@Immutable
data class ColourSwatchUi(
    val label: String,
    val hexCode: String = "—",
    val rgbValue: String = "—",
    val swatchColor: Color? = null,
)

/**
 * Static catalogue definitions for Home categories and Analysis Progress stages.
 * Contains zero fabricated analysis results.
 */
object SearchAiCatalog {
    val categories: List<AnalysisCategoryItem> = listOf(
        AnalysisCategoryItem(
            id = "objects",
            title = "Object Analysis",
            description = "Inspect items, categories & attributes",
            accentColor = CategoryObjectTint,
            destinationRoute = SearchAiRoute.OBJECT_DETAILS,
        ),
        AnalysisCategoryItem(
            id = "characters",
            title = "Character Analysis",
            description = "Clothing, accessories & visible pose",
            accentColor = CategoryCharacterTint,
            destinationRoute = SearchAiRoute.CHARACTER_DETAILS,
        ),
        AnalysisCategoryItem(
            id = "scene",
            title = "Scene Analysis",
            description = "Environment, foreground & depth",
            accentColor = CategorySceneTint,
            destinationRoute = SearchAiRoute.RESULTS,
        ),
        AnalysisCategoryItem(
            id = "text",
            title = "Text Recognition",
            description = "Extract & format visible text",
            accentColor = CategoryTextTint,
            destinationRoute = SearchAiRoute.OCR_RESULTS,
        ),
        AnalysisCategoryItem(
            id = "colour",
            title = "Colour Analysis",
            description = "Dominant palette, HEX & RGB codes",
            accentColor = CategoryColourTint,
            destinationRoute = SearchAiRoute.COLOUR_ANALYSIS,
        ),
        AnalysisCategoryItem(
            id = "art_style",
            title = "Art Style",
            description = "Anime, photo, 3D or digital art",
            accentColor = CategoryArtStyleTint,
            destinationRoute = SearchAiRoute.RESULTS,
        ),
        AnalysisCategoryItem(
            id = "lighting",
            title = "Lighting Analysis",
            description = "Direction, shadows & highlights",
            accentColor = CategoryLightingTint,
            destinationRoute = SearchAiRoute.RESULTS,
        ),
        AnalysisCategoryItem(
            id = "quality",
            title = "Image Quality",
            description = "Resolution, sharpness & noise",
            accentColor = CategoryQualityTint,
            destinationRoute = SearchAiRoute.RESULTS,
        ),
    )

    val defaultAnalysisStages: List<AnalysisStageItem> = listOf(
        AnalysisStageItem(1, "Image Preparation", "Validate metadata and prepare local input"),
        AnalysisStageItem(2, "Image Understanding", "Evaluate core visual context"),
        AnalysisStageItem(3, "Object Recognition", "Identify visible objects and positions"),
        AnalysisStageItem(4, "Character Analysis", "Describe clothing, pose and accessories"),
        AnalysisStageItem(5, "Scene Understanding", "Separate environment, foreground and background"),
        AnalysisStageItem(6, "Colour Analysis", "Sample dominant palette, HEX and RGB values"),
        AnalysisStageItem(7, "Text Recognition", "Extract readable text and language"),
        AnalysisStageItem(8, "Image Quality Assessment", "Assess sharpness, blur and noise"),
        AnalysisStageItem(9, "Final Report Preparation", "Assemble structured report sections"),
    )

    val artStyleOptions: List<String> = listOf(
        "Anime",
        "Cartoon",
        "Realistic",
        "Digital painting",
        "3D render",
        "Photography",
    )

    val emptyColourSlots: List<ColourSwatchUi> = listOf(
        ColourSwatchUi(label = "Primary Dominant"),
        ColourSwatchUi(label = "Secondary Dominant"),
        ColourSwatchUi(label = "Accent Tone"),
        ColourSwatchUi(label = "Background Tone"),
    )
}
