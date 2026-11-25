package com.ravi.fit.ui.strength

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.ui.theme.FitTheme

/** Outer padding around the scrollable Strength Hub screen. */
private val ScreenPadding = 16.dp

/** Vertical gap between routine cards on the Strength Hub screen. */
private val CardSpacing = 14.dp

/** Internal padding inside each strength routine card. */
private val CardPadding = 16.dp

/** Vertical spacing between items inside a routine card. */
private val CardInnerSpacing = 10.dp

/** Compact vertical gap between header title and subtitle. */
private val HeaderTextSpacing = 4.dp

/** Horizontal gap between leading icons and labels. */
private val InlineSpacing = 8.dp

/** Corner radius for the movement-focus badge pill. */
private val BadgeCornerRadius = 16.dp

/** Horizontal padding inside the movement-focus badge pill. */
private val BadgeHorizontalPadding = 10.dp

/** Vertical padding inside the movement-focus badge pill. */
private val BadgeVerticalPadding = 4.dp

/** Pixel phone viewport width in dp used by Compose Previews. */
private const val PREVIEW_WIDTH_DP = 411

/** Pixel phone viewport height in dp used by Compose Previews. */
private const val PREVIEW_HEIGHT_DP = 891

/**
 * Immutable Phase 1 summary of one personal strength or timed-circuit template from the PRD.
 *
 * @property title Canonical template name displayed on the routine card.
 * @property focusBadge Short biomechanical or format tag shown above the title.
 * @property movementsSummary Concise list of exercises and set/timer structure.
 */
internal data class StrengthRoutineSummary(
    val title: String,
    val focusBadge: String,
    val movementsSummary: String,
)

/**
 * Pre-seeded personal strength routines defined in `docs/PRD.md` (§3 Phase 3).
 */
private val DefaultStrengthRoutines: List<StrengthRoutineSummary> = listOf(
    StrengthRoutineSummary(
        title = "Heavy Benchpress Based",
        focusBadge = "Horizontal Push + Hinge",
        movementsSummary = "Bench Press (ramping), RDLs / Single-Leg RDLs, Face Pulls, " +
            "Dips / Single-Arm Pulldowns, Leg Raises.",
    ),
    StrengthRoutineSummary(
        title = "Heavy Squat Based",
        focusBadge = "Quad Squat + Vertical Pull",
        movementsSummary = "Squat (ramping), Assisted Pull-ups, Face Pulls, " +
            "Bulgarian Split Squats, Hollow Body Hold.",
    ),
    StrengthRoutineSummary(
        title = "Heavy Deadlift Based",
        focusBadge = "Posterior Hinge + Overhead Press",
        movementsSummary = "Deadlift / RDLs (ramping), Overhead Press, Seated Cable / DB Rows, " +
            "Dips, Farmer's Carries.",
    ),
    StrengthRoutineSummary(
        title = "Home Full Body (Timed Circuit)",
        focusBadge = "45s / 30s / 90s × 3 + Core",
        movementsSummary = "Pull-up + Negatives, Goblet Squats, Neutral Grip Press, Kickstand RDLs, " +
            "DB Floor Press + 20s / 10s × 2 Core Finisher (Haptics-Only Timers).",
    ),
)

/**
 * Phase 1 Strength Hub listing the four personal strength and timed-circuit routines with their
 * movement-pattern summaries, ready for Room-backed RIR session logging in Phase 3.
 *
 * @param modifier Optional [Modifier] applied to the scrollable root container.
 */
@Composable
fun StrengthHubScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(CardSpacing),
    ) {
        StrengthHubHeader()
        DefaultStrengthRoutines.forEach { routine ->
            StrengthRoutineCard(routine = routine)
        }
        StrengthAutoregulationBanner()
    }
}

/**
 * Title and sports-science subtitle at the top of [StrengthHubScreen].
 */
@Composable
private fun StrengthHubHeader() {
    Column(verticalArrangement = Arrangement.spacedBy(HeaderTextSpacing)) {
        Text(
            text = "Strength & Circuits",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "4 personal routines • RIR autoregulation & haptics-only rest timers",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Material 3 card presenting a single [StrengthRoutineSummary].
 *
 * @param routine Routine metadata and movement summary to render.
 */
@Composable
private fun StrengthRoutineCard(routine: StrengthRoutineSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            RoutineFocusBadge(focusBadge = routine.focusBadge)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = routine.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = routine.movementsSummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Compact pill badge displaying the biomechanical movement focus for a strength template.
 *
 * @param focusBadge Short movement focus text.
 */
@Composable
private fun RoutineFocusBadge(focusBadge: String) {
    Surface(
        shape = RoundedCornerShape(BadgeCornerRadius),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = focusBadge,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(
                horizontal = BadgeHorizontalPadding,
                vertical = BadgeVerticalPadding,
            ),
        )
    }
}

/**
 * Informational footer explaining how live RIR logging, swaps, and Health Connect writes unlock in Phase 3.
 */
@Composable
private fun StrengthAutoregulationBanner() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(
            modifier = Modifier.padding(CardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(InlineSpacing),
        ) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Text(
                text = "Live session cloning, RIR 0–4 autoregulation, movement swaps, and Health Connect " +
                    "writes unlock in Phase 3 — strictly zero audio focus.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

/**
 * Light-mode Pixel phone Compose Preview for [StrengthHubScreen].
 */
@Preview(
    name = "Strength Hub - Light",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun StrengthHubScreenLightPreview() {
    FitTheme(darkTheme = false) {
        Surface {
            StrengthHubScreen()
        }
    }
}

/**
 * Dark-mode Pixel phone Compose Preview for [StrengthHubScreen].
 */
@Preview(
    name = "Strength Hub - Dark",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun StrengthHubScreenDarkPreview() {
    FitTheme(darkTheme = true) {
        Surface {
            StrengthHubScreen()
        }
    }
}
