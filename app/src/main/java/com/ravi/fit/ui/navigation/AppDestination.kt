package com.ravi.fit.ui.navigation

import android.net.Uri

/**
 * Top-level bottom navigation tabs in the Fit phone application shell.
 *
 * @property route Unique Navigation Compose destination route string.
 * @property label Short human-readable label displayed in the bottom navigation bar.
 */
enum class TopLevelTab(
    val route: String,
    val label: String,
) {
    /** Daily hybrid adherence overview and quick workout launchpad. */
    TODAY(route = "today", label = "Today"),

    /** Two-stage aerobic Zone 2 base builder and NRC companion run log. */
    RUNS(route = "runs", label = "Runs"),

    /** Personal autoregulated strength and timed-circuit template hub. */
    STRENGTH(route = "strength", label = "Strength"),

    /** Zone 2 BPM bounds, running stage, weekly goal, and Health Connect preferences. */
    SETTINGS(route = "settings", label = "Settings"),
}

/**
 * Non-tab destination route patterns and URI-safe navigation builders for detail flows.
 */
object AppRoutes {
    /** Navigation route argument key carrying a Health Connect run `sessionId`. */
    const val SESSION_ID_ARG: String = "sessionId"

    /** Navigation Compose route pattern for the full-screen Run Detail view. */
    const val RUN_DETAIL_PATTERN: String = "run_detail/{$SESSION_ID_ARG}"

    /** Navigation Compose route for the full-screen Program & Template Studio editor. */
    const val TEMPLATE_STUDIO: String = "template_studio"

    /** Navigation Compose route for the full-screen active strength & timed-circuit logger. */
    const val ACTIVE_WORKOUT: String = "active_workout"

    /**
     * Builds a URI-encoded Run Detail navigation route for [sessionId].
     *
     * @param sessionId Unique Health Connect exercise session identifier to open.
     * @return Concrete route string matching [RUN_DETAIL_PATTERN].
     */
    fun runDetail(sessionId: String): String = "run_detail/${Uri.encode(sessionId)}"
}
