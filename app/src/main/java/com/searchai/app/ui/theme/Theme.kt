package com.searchai.app.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val SearchAiDarkColorScheme = darkColorScheme(
    primary = PurplePrimary,
    onPrimary = OnPurplePrimary,
    primaryContainer = PurpleContainer,
    onPrimaryContainer = OnPurpleContainer,
    secondary = BlueSecondary,
    onSecondary = OnBlueSecondary,
    secondaryContainer = BlueContainer,
    onSecondaryContainer = OnBlueContainer,
    tertiary = CyanAccent,
    onTertiary = OnBlueSecondary,
    background = CharcoalBackground,
    onBackground = TextPrimaryDark,
    surface = DarkSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = CharcoalBackground,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceElevated,
    surfaceContainerHigh = DarkSurfaceHigh,
    surfaceContainerHighest = DarkOutlineSubtle,
    outline = DarkOutline,
    outlineVariant = DarkOutlineSubtle,
    error = StatusError,
    onError = CharcoalBackground,
    errorContainer = StatusErrorContainer,
    onErrorContainer = StatusError,
)

private val SearchAiLightColorScheme = lightColorScheme(
    primary = PrimaryLight,
    onPrimary = OnPrimaryLight,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,
    secondary = SecondaryLight,
    onSecondary = OnSecondaryLight,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,
    background = BackgroundLight,
    onBackground = OnBackgroundLight,
    surface = SurfaceLight,
    onSurface = OnBackgroundLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    outlineVariant = SurfaceVariantLight,
)

/**
 * Convenience accessor for Search AI design tokens.
 */
object SearchAiThemeTokens {
    val spacing: SearchAiSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalSpacing.current
}

/**
 * Search AI Material 3 theme. Defaults to the premium dark charcoal/purple/blue identity.
 */
@Composable
fun SearchAiTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) SearchAiDarkColorScheme else SearchAiLightColorScheme
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalSpacing provides SearchAiSpacing()) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SearchAiTypography,
            shapes = SearchAiShapes,
            content = content,
        )
    }
}
