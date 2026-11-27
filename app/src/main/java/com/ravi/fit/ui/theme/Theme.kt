package com.ravi.fit.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Immutable semantic multi-accent palette separating Zone 2 / completion (Emerald),
 * diagnosis / layoff caution (Amber), failure / peak soreness alerts (Coral), and
 * AI Coach targets (Cobalt) atop neutral zinc surfaces.
 *
 * @property zoneAccent High-contrast Emerald accent for Zone 2, completed sets, and streaks.
 * @property zoneContainer Soft Emerald container fill for Zone 2 status pills and debrief sections.
 * @property onZoneContainer Foreground ink rendered atop [zoneContainer].
 * @property cautionAccent High-contrast Amber accent for diagnosis, layoff re-entry, and HR caps.
 * @property cautionContainer Soft Amber container fill for caution banners and re-entry badges.
 * @property onCautionContainer Foreground ink rendered atop [cautionContainer].
 * @property alertAccent High-contrast Coral accent for `RIR 0`, over-zone spikes, and peak soreness alerts.
 * @property alertContainer Soft Coral container fill for alert banners.
 * @property onAlertContainer Foreground ink rendered atop [alertContainer].
 * @property coachAccent High-contrast Cobalt accent for AI Coach focus targets and `🎯` RIR markers.
 * @property coachContainer Soft Cobalt container fill for Coach focus cards and chips.
 * @property onCoachContainer Foreground ink rendered atop [coachContainer].
 */
@Immutable
data class FitSemanticColors(
    val zoneAccent: Color,
    val zoneContainer: Color,
    val onZoneContainer: Color,
    val cautionAccent: Color,
    val cautionContainer: Color,
    val onCautionContainer: Color,
    val alertAccent: Color,
    val alertContainer: Color,
    val onAlertContainer: Color,
    val coachAccent: Color,
    val coachContainer: Color,
    val onCoachContainer: Color,
)

/** Light-mode [FitSemanticColors] mapping Emerald, Amber, Coral, and Cobalt tokens. */
private val LightFitSemanticColors = FitSemanticColors(
    zoneAccent = EmeraldTertiaryLight,
    zoneContainer = EmeraldTertiaryContainerLight,
    onZoneContainer = OnEmeraldTertiaryContainerLight,
    cautionAccent = AmberCautionLight,
    cautionContainer = AmberCautionContainerLight,
    onCautionContainer = OnAmberCautionContainerLight,
    alertAccent = CoralErrorLight,
    alertContainer = CoralErrorContainerLight,
    onAlertContainer = OnCoralErrorContainerLight,
    coachAccent = CobaltCoachAccentLight,
    coachContainer = CobaltContainerLight,
    onCoachContainer = OnCobaltContainerLight,
)

/** Dark-mode [FitSemanticColors] mapping luminous Emerald, Amber, Coral, and Cobalt tokens. */
private val DarkFitSemanticColors = FitSemanticColors(
    zoneAccent = EmeraldTertiaryDark,
    zoneContainer = EmeraldTertiaryContainerDark,
    onZoneContainer = OnEmeraldTertiaryContainerDark,
    cautionAccent = AmberCautionDark,
    cautionContainer = AmberCautionContainerDark,
    onCautionContainer = OnAmberCautionContainerDark,
    alertAccent = CoralErrorDark,
    alertContainer = CoralErrorContainerDark,
    onAlertContainer = OnCoralErrorContainerDark,
    coachAccent = CobaltPrimaryDark,
    coachContainer = CobaltContainerDark,
    onCoachContainer = OnCobaltContainerDark,
)

/**
 * CompositionLocal providing active [FitSemanticColors] tokens throughout the Compose hierarchy.
 */
val LocalFitSemanticColors = staticCompositionLocalOf { LightFitSemanticColors }

/**
 * Accessor object exposing Phase 8 semantic multi-accent tokens alongside [MaterialTheme].
 */
object FitThemeTokens {
    /** Current [FitSemanticColors] matching the active light or dark [FitTheme]. */
    val semanticColors: FitSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFitSemanticColors.current
}

/**
 * Deterministic neutral Zinc and Cobalt Material 3 light color scheme.
 */
private val FitLightColorScheme = lightColorScheme(
    primary = CobaltPrimaryLight,
    onPrimary = OnCobaltPrimaryLight,
    primaryContainer = CobaltContainerLight,
    onPrimaryContainer = OnCobaltContainerLight,
    secondary = ZincSecondaryLight,
    onSecondary = OnZincSecondaryLight,
    secondaryContainer = ZincSecondaryContainerLight,
    onSecondaryContainer = OnZincSecondaryContainerLight,
    tertiary = EmeraldTertiaryLight,
    onTertiary = OnEmeraldTertiaryLight,
    tertiaryContainer = EmeraldTertiaryContainerLight,
    onTertiaryContainer = OnEmeraldTertiaryContainerLight,
    error = CoralErrorLight,
    onError = OnCoralErrorLight,
    errorContainer = CoralErrorContainerLight,
    onErrorContainer = OnCoralErrorContainerLight,
    background = NeutralBackgroundLight,
    onBackground = OnNeutralBackgroundLight,
    surface = NeutralSurfaceLight,
    onSurface = OnNeutralSurfaceLight,
    surfaceVariant = NeutralSurfaceVariantLight,
    onSurfaceVariant = OnNeutralSurfaceVariantLight,
    surfaceContainerLowest = NeutralSurfaceContainerLowestLight,
    surfaceContainerLow = NeutralSurfaceContainerLowLight,
    surfaceContainer = NeutralSurfaceContainerLight,
    surfaceContainerHigh = NeutralSurfaceContainerHighLight,
    surfaceContainerHighest = NeutralSurfaceContainerHighestLight,
    surfaceBright = NeutralSurfaceBrightLight,
    surfaceDim = NeutralSurfaceDimLight,
    inverseSurface = NeutralInverseSurfaceLight,
    inverseOnSurface = NeutralInverseOnSurfaceLight,
    inversePrimary = CobaltPrimaryDark,
    outline = NeutralOutlineLight,
    outlineVariant = NeutralOutlineVariantLight,
)

/**
 * Deterministic neutral Charcoal-Zinc and Cobalt Material 3 dark color scheme.
 */
private val FitDarkColorScheme = darkColorScheme(
    primary = CobaltPrimaryDark,
    onPrimary = OnCobaltPrimaryDark,
    primaryContainer = CobaltContainerDark,
    onPrimaryContainer = OnCobaltContainerDark,
    secondary = ZincSecondaryDark,
    onSecondary = OnZincSecondaryDark,
    secondaryContainer = ZincSecondaryContainerDark,
    onSecondaryContainer = OnZincSecondaryContainerDark,
    tertiary = EmeraldTertiaryDark,
    onTertiary = OnEmeraldTertiaryDark,
    tertiaryContainer = EmeraldTertiaryContainerDark,
    onTertiaryContainer = OnEmeraldTertiaryContainerDark,
    error = CoralErrorDark,
    onError = OnCoralErrorDark,
    errorContainer = CoralErrorContainerDark,
    onErrorContainer = OnCoralErrorContainerDark,
    background = NeutralBackgroundDark,
    onBackground = OnNeutralBackgroundDark,
    surface = NeutralSurfaceDark,
    onSurface = OnNeutralSurfaceDark,
    surfaceVariant = NeutralSurfaceVariantDark,
    onSurfaceVariant = OnNeutralSurfaceVariantDark,
    surfaceContainerLowest = NeutralSurfaceContainerLowestDark,
    surfaceContainerLow = NeutralSurfaceContainerLowDark,
    surfaceContainer = NeutralSurfaceContainerDark,
    surfaceContainerHigh = NeutralSurfaceContainerHighDark,
    surfaceContainerHighest = NeutralSurfaceContainerHighestDark,
    surfaceBright = NeutralSurfaceBrightDark,
    surfaceDim = NeutralSurfaceDimDark,
    inverseSurface = NeutralInverseSurfaceDark,
    inverseOnSurface = NeutralInverseOnSurfaceDark,
    inversePrimary = CobaltPrimaryLight,
    outline = NeutralOutlineDark,
    outlineVariant = NeutralOutlineVariantDark,
)

/**
 * Root Material 3 theme wrapper for the Fit Pixel phone app providing deterministic neutral
 * zinc/charcoal surfaces, Cobalt primary tokens, and [FitThemeTokens.semanticColors].
 *
 * @param darkTheme Whether dark color tokens should be applied; defaults to system dark mode.
 * @param content Composable UI hierarchy styled by this theme.
 */
@Composable
fun FitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) FitDarkColorScheme else FitLightColorScheme
    val semanticColors = if (darkTheme) DarkFitSemanticColors else LightFitSemanticColors
    CompositionLocalProvider(LocalFitSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FitTypography,
            content = content,
        )
    }
}
