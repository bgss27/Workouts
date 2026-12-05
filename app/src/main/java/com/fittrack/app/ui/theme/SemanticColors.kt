package com.fittrack.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Semantic colors that aren't covered by Material 3's role-based scheme.
 * Used for trend/recommendation accents in insights and suggestion cards.
 * Light/dark variants are tuned for contrast on each surface.
 */
data class FitTrackColors(
    val success: Color,
    val warning: Color,
    val danger: Color,
    /** Cool blue for informational accents and tags that must not read as the lime accent. */
    val info: Color,
)

val LightFitTrackColors = FitTrackColors(
    success = SuccessLight,
    warning = WarningLight,
    danger = DangerLight,
    info = InfoLight,
)

val DarkFitTrackColors = FitTrackColors(
    success = SuccessDark,
    warning = WarningDark,
    danger = DangerDark,
    info = InfoDark,
)

val LocalFitTrackColors = staticCompositionLocalOf { DarkFitTrackColors }
val LocalIsDarkTheme = staticCompositionLocalOf { true }

object FitTrackTheme {
    val colors: FitTrackColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFitTrackColors.current

    val isDark: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalIsDarkTheme.current
}
