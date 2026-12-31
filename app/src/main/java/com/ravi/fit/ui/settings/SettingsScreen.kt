package com.ravi.fit.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.R
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.settings.recoveryCeilingBpm
import com.ravi.fit.data.sync.SyncState
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens

/** Horizontal padding around the scrollable settings list. */
private val ScreenPadding = 16.dp

/** Vertical gap between grouped settings sections. */
private val SectionListSpacing = 16.dp

/** Internal padding inside each grouped settings block. */
private val BlockContentPadding = 16.dp

/** Vertical spacing between elements inside a grouped block. */
private val BlockInnerSpacing = 10.dp

/** Vertical padding inside 1-line status rows in Connections & Setup. */
private val StatusRowVerticalPadding = 12.dp

/** Horizontal padding inside 1-line status rows in Connections & Setup. */
private val StatusRowHorizontalPadding = 16.dp

/** Bottom padding below each section header title. */
private val SectionTitleBottomPadding = 6.dp

/** Horizontal inset for section header titles. */
private val SectionTitleHorizontalPadding = 4.dp

/** Compact vertical spacing between paired labels and captions. */
private val CompactTextSpacing = 4.dp

/** Spacing between stepper buttons and inline icons. */
private val ControlInlineSpacing = 8.dp

/** Horizontal padding inside compact stepper buttons. */
private val StepperHorizontalPadding = 14.dp

/** Vertical padding inside compact stepper buttons. */
private val StepperVerticalPadding = 8.dp

/** Hairline border stroke width for grouped containers. */
private val HairlineStrokeWidth = 1.dp

/** Corner radius for grouped hairline containers. */
private val HairlineCornerRadius = 16.dp

/** Minimum accessible touch target height for rows, toggles, and buttons. */
private val TouchTargetMinHeight = 48.dp

/** Minimum row height for 1-line Connections & Setup rows. */
private val ConnectionRowMinHeight = 56.dp

/** Horizontal padding inside modal drill-down bottom sheets. */
private val SheetHorizontalPadding = 20.dp

/** Vertical padding inside modal drill-down bottom sheets. */
private val SheetVerticalPadding = 16.dp

/** Horizontal padding inside modal sheet action buttons so labels stay unclipped at 1.3x font scale. */
private val SheetActionHorizontalPadding = 12.dp

/** Vertical padding inside modal sheet action buttons. */
private val SheetActionVerticalPadding = 4.dp

/** Single-BPM increment/decrement delta for Zone 2 stepper buttons. */
private const val SINGLE_BPM_STEP = 1

/** Single-session increment/decrement delta for the weekly goal stepper. */
private const val SINGLE_SESSION_STEP = 1

/** Full weight share for flexible text columns inside horizontal rows. */
private const val FLEX_TEXT_WEIGHT = 1f

/** Single-line text constraint for compact status indicators. */
private const val SINGLE_LINE = 1

/** Pixel phone viewport width in dp used by Compose Previews. */
private const val PREVIEW_WIDTH_DP = 411

/** Pixel phone viewport height in dp used by Compose Previews. */
private const val PREVIEW_HEIGHT_DP = 891

/**
 * Identifies which drill-down modal sheet is currently open from `Connections & Setup`.
 */
private enum class SettingsConnectionSheet {
    HEALTH_CONNECT,
    CLOUD_SYNC,
    AI_COACH,
    GITHUB_FEEDBACK,
    WATCH_SETUP,
}

/**
 * Scrollable Settings screen organizing training preferences, gym & timer rules, and external
 * connections into 3 crisp hairline-grouped sections (`Training Targets`, `Gym & Timers`,
 * `Connections & Setup`) with modal drill-down sheets for AI Coach, Cloud Sync, Health Connect,
 * GitHub Feedback PAT, and Watch + NRC setup.
 *
 * @param uiState Current [SettingsUiState] snapshot rendered across the grouped sections.
 * @param onAdjustFloorBpm Callback invoked with a signed BPM delta to adjust the Zone 2 floor.
 * @param onAdjustCeilingBpm Callback invoked with a signed BPM delta to adjust the Zone 2 ceiling.
 * @param onResetZoneToDefault Callback invoked to reset Zone 2 bounds to `126–144 BPM`.
 * @param onSelectRunningStage Callback invoked when the user switches [RunningStage].
 * @param onAdjustWeeklyGoal Callback invoked with a signed session delta for the weekly goal.
 * @param onHealthConnectAction Callback invoked to request permissions or open Health Connect.
 * @param onSelectCoachModel Legacy fallback callback invoked only when [onSelectCoachModelId] is `null`.
 * @param onSaveGeminiApiKey Callback invoked to encrypt and store a Gemini API key on device.
 * @param onClearGeminiApiKey Callback invoked to delete a stored on-device Gemini API key.
 * @param onSaveAthleteProfile Callback invoked to persist personal athlete profile context.
 * @param onSetTimerFiveSecondAudioCueEnabled Callback invoked to toggle the 5-second countdown audio cue.
 * @param onSelectGymExperienceMode Callback invoked when switching [GymExperienceMode] (`BEGINNER` or `ADVANCED`).
 * @param onSaveGitHubFeedbackToken Callback invoked to encrypt and store a GitHub PAT for in-app feedback.
 * @param onClearGitHubFeedbackToken Callback invoked to delete a stored encrypted GitHub PAT.
 * @param onOpenFeedback Callback invoked to open the global in-app Feedback & Bug Reporter sheet.
 * @param onSignInWithGoogle Callback invoked to launch Google Sign-In for optional Cloud Sync.
 * @param onSyncCloudNow Callback invoked to trigger an immediate bidirectional Cloud Sync pass.
 * @param onSignOutFromCloud Callback invoked to sign out of Firebase without wiping local Room data.
 * @param onSelectCoachModelId Optional callback invoked when choosing a dynamic Gemini model ID (`"auto"` or slug).
 * @param onRefreshAvailableModels Callback invoked to fetch live Gemini models via `GET /v1beta/models`.
 * @param modifier Optional [Modifier] applied to the scrollable root container.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: SettingsUiState,
    onAdjustFloorBpm: (Int) -> Unit,
    onAdjustCeilingBpm: (Int) -> Unit,
    onResetZoneToDefault: () -> Unit,
    onSelectRunningStage: (RunningStage) -> Unit,
    onAdjustWeeklyGoal: (Int) -> Unit,
    onHealthConnectAction: () -> Unit,
    onSelectCoachModel: (GeminiCoachModel) -> Unit = {},
    onSaveGeminiApiKey: (String) -> Unit = {},
    onClearGeminiApiKey: () -> Unit = {},
    onSaveAthleteProfile: (String) -> Unit = {},
    onSetTimerFiveSecondAudioCueEnabled: (Boolean) -> Unit = {},
    onSelectGymExperienceMode: (GymExperienceMode) -> Unit = {},
    onSaveGitHubFeedbackToken: (String) -> Unit = {},
    onClearGitHubFeedbackToken: () -> Unit = {},
    onOpenFeedback: () -> Unit = {},
    onSignInWithGoogle: () -> Unit = {},
    onSyncCloudNow: () -> Unit = {},
    onSignOutFromCloud: () -> Unit = {},
    onSelectCoachModelId: ((String) -> Unit)? = null,
    onRefreshAvailableModels: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var activeSheet by rememberSaveable { mutableStateOf<SettingsConnectionSheet?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(ScreenPadding)
            .testTag("settings_scroll_column"),
        verticalArrangement = Arrangement.spacedBy(SectionListSpacing),
    ) {
        SettingsScreenHeader(onOpenFeedback = onOpenFeedback)
        TrainingTargetsGroup(
            settings = uiState.settings,
            onAdjustFloorBpm = onAdjustFloorBpm,
            onAdjustCeilingBpm = onAdjustCeilingBpm,
            onResetZoneToDefault = onResetZoneToDefault,
            onSelectRunningStage = onSelectRunningStage,
            onAdjustWeeklyGoal = onAdjustWeeklyGoal,
        )
        GymAndTimersGroup(
            activeMode = uiState.settings.gymExperienceMode,
            fiveSecondAudioCueEnabled = uiState.settings.timerFiveSecondAudioCueEnabled,
            onSelectGymExperienceMode = onSelectGymExperienceMode,
            onToggleFiveSecondAudioCue = onSetTimerFiveSecondAudioCueEnabled,
        )
        ConnectionsAndSetupGroup(
            uiState = uiState,
            onOpenSheet = { sheet -> activeSheet = sheet },
            onOpenFeedback = onOpenFeedback,
        )
    }

    activeSheet?.let { destination ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activeSheet = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.testTag(resolveSheetTestTag(destination)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = SheetHorizontalPadding, vertical = SheetVerticalPadding),
                verticalArrangement = Arrangement.spacedBy(BlockInnerSpacing),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    IconButton(
                        onClick = { activeSheet = null },
                        modifier = Modifier
                            .defaultMinSize(minWidth = TouchTargetMinHeight, minHeight = TouchTargetMinHeight)
                            .testTag("settings_sheet_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close sheet",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                when (destination) {
                    SettingsConnectionSheet.HEALTH_CONNECT -> HealthConnectSheetContent(
                        healthPermissions = uiState.healthPermissions,
                        onHealthConnectAction = onHealthConnectAction,
                    )
                    SettingsConnectionSheet.CLOUD_SYNC -> CloudSyncSheetContent(
                        cloudSync = uiState.cloudSync,
                        onSignInWithGoogle = onSignInWithGoogle,
                        onSyncNow = onSyncCloudNow,
                        onSignOut = onSignOutFromCloud,
                    )
                    SettingsConnectionSheet.AI_COACH -> AiCoachSettingsSheetContent(
                        vaultStatus = uiState.apiKeyVaultStatus,
                        cloudSync = uiState.cloudSync,
                        availableModels = uiState.availableModels,
                        athleteProfileSummary = uiState.settings.athleteProfileSummary,
                        onSelectCoachModel = onSelectCoachModel,
                        onSelectCoachModelId = onSelectCoachModelId,
                        onRefreshAvailableModels = onRefreshAvailableModels,
                        onSaveApiKey = onSaveGeminiApiKey,
                        onClearApiKey = onClearGeminiApiKey,
                        onSaveAthleteProfile = onSaveAthleteProfile,
                    )
                    SettingsConnectionSheet.GITHUB_FEEDBACK -> GitHubFeedbackSheetContent(
                        vaultStatus = uiState.gitHubTokenVaultStatus,
                        onSaveToken = onSaveGitHubFeedbackToken,
                        onClearToken = onClearGitHubFeedbackToken,
                        onOpenFeedback = {
                            activeSheet = null
                            onOpenFeedback()
                        },
                    )
                    SettingsConnectionSheet.WATCH_SETUP -> WatchSetupSheetContent()
                }
            }
        }
    }
}

/**
 * Resolves the deterministic Compose UI test tag for each drill-down [SettingsConnectionSheet].
 *
 * @param destination Active [SettingsConnectionSheet] being displayed.
 */
private fun resolveSheetTestTag(destination: SettingsConnectionSheet): String = when (destination) {
    SettingsConnectionSheet.HEALTH_CONNECT -> "health_connect_sheet"
    SettingsConnectionSheet.CLOUD_SYNC -> "cloud_sync_sheet"
    SettingsConnectionSheet.AI_COACH -> "ai_coach_sheet"
    SettingsConnectionSheet.GITHUB_FEEDBACK -> "github_feedback_sheet"
    SettingsConnectionSheet.WATCH_SETUP -> "watch_setup_sheet"
}

/**
 * Reusable hairline-bordered section container grouping related settings rows with `1dp`
 * `outlineVariant` borders and calm recessed surface fill.
 *
 * @param title Section title rendered cleanly above the hairline box.
 * @param testTag Deterministic UI test tag attached to the container.
 * @param content Child rows separated by hairline dividers.
 */
@Composable
private fun SettingsHairlineGroup(
    title: String,
    testTag: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(
                start = SectionTitleHorizontalPadding,
                bottom = SectionTitleBottomPadding,
            ),
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag),
            shape = RoundedCornerShape(HairlineCornerRadius),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(HairlineStrokeWidth, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content,
            )
        }
    }
}

/**
 * Top title, subtitle, and muted top-right feedback trigger (`global_feedback_trigger`).
 *
 * @param onOpenFeedback Callback opening the global in-app Feedback & Bug Reporter sheet.
 */
@Composable
private fun SettingsScreenHeader(
    onOpenFeedback: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
    ) {
        Column(
            modifier = Modifier.weight(FLEX_TEXT_WEIGHT),
            verticalArrangement = Arrangement.spacedBy(CompactTextSpacing),
        ) {
            Text(
                text = "Training & Sync Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Zone 2, gym timers & connected services.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(
            onClick = onOpenFeedback,
            modifier = Modifier
                .defaultMinSize(minWidth = TouchTargetMinHeight, minHeight = TouchTargetMinHeight)
                .testTag("global_feedback_trigger"),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_sf_feedback),
                contentDescription = "Send feedback or report bug",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Section 1 (`Training Targets`): Zone 2 BPM bounds, Aerobic Running Stage, and Weekly Hybrid Goal
 * combined inside a single hairline-grouped container.
 */
@Composable
private fun TrainingTargetsGroup(
    settings: UserSettings,
    onAdjustFloorBpm: (Int) -> Unit,
    onAdjustCeilingBpm: (Int) -> Unit,
    onResetZoneToDefault: () -> Unit,
    onSelectRunningStage: (RunningStage) -> Unit,
    onAdjustWeeklyGoal: (Int) -> Unit,
) {
    SettingsHairlineGroup(
        title = "Training Targets",
        testTag = "settings_group_training_targets",
    ) {
        ZoneBandBlock(
            settings = settings,
            onAdjustFloorBpm = onAdjustFloorBpm,
            onAdjustCeilingBpm = onAdjustCeilingBpm,
            onResetZoneToDefault = onResetZoneToDefault,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        RunningStageBlock(
            activeStage = settings.runningStage,
            onSelectRunningStage = onSelectRunningStage,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        WeeklyGoalBlock(
            weeklyGoalSessions = settings.weeklyGoalSessions,
            onAdjustWeeklyGoal = onAdjustWeeklyGoal,
        )
    }
}

/**
 * Section 2 (`Gym & Timers`): Strength Swap Experience and Rest & Circuit Timer Alerts combined
 * inside a single hairline-grouped container.
 */
@Composable
private fun GymAndTimersGroup(
    activeMode: GymExperienceMode,
    fiveSecondAudioCueEnabled: Boolean,
    onSelectGymExperienceMode: (GymExperienceMode) -> Unit,
    onToggleFiveSecondAudioCue: (Boolean) -> Unit,
) {
    SettingsHairlineGroup(
        title = "Gym & Timers",
        testTag = "settings_group_gym_timers",
    ) {
        GymExperienceModeBlock(
            activeMode = activeMode,
            onSelectGymExperienceMode = onSelectGymExperienceMode,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        TimerAlertsBlock(
            fiveSecondAudioCueEnabled = fiveSecondAudioCueEnabled,
            onToggleFiveSecondAudioCue = onToggleFiveSecondAudioCue,
        )
    }
}

/**
 * Section 3 (`Connections & Setup`): 1-line status rows for Health Connect, Cloud Sync,
 * Gemini AI Coach, GitHub Feedback, Send Feedback / Report Bug, and Pixel Watch 3 + NRC Setup.
 */
@Composable
private fun ConnectionsAndSetupGroup(
    uiState: SettingsUiState,
    onOpenSheet: (SettingsConnectionSheet) -> Unit,
    onOpenFeedback: () -> Unit,
) {
    val semantics = FitThemeTokens.semanticColors
    val hc = uiState.healthPermissions
    val hcStatusText = if (hc.allPermissionsGranted) {
        "${hc.grantedPermissions.size}/${hc.requiredPermissions.size} ✓"
    } else {
        "${hc.grantedPermissions.size}/${hc.requiredPermissions.size} · Setup"
    }
    val hcStatusColor = if (hc.allPermissionsGranted) semantics.zoneAccent else semantics.cautionAccent

    val cloudStatusText = when {
        !uiState.cloudSync.isAvailable -> "Local-Only"
        uiState.cloudSync.isSignedIn -> when (uiState.cloudSync.syncState) {
            is SyncState.Syncing -> "Syncing…"
            is SyncState.Error -> "Sync Error"
            else -> "Signed in ✓"
        }
        else -> "Sign in"
    }
    val cloudStatusColor = when {
        !uiState.cloudSync.isAvailable -> MaterialTheme.colorScheme.onSurfaceVariant
        uiState.cloudSync.isSignedIn && uiState.cloudSync.syncState is SyncState.Error -> semantics.alertAccent
        uiState.cloudSync.isSignedIn -> semantics.zoneAccent
        else -> MaterialTheme.colorScheme.primary
    }

    val modelLabel = uiState.settings.resolveSelectedModelDisplayLabel()
    val aiStatusText = if (uiState.apiKeyVaultStatus.isConfigured) {
        "$modelLabel ✓"
    } else {
        "Setup"
    }
    val aiStatusColor = if (uiState.apiKeyVaultStatus.isConfigured) {
        semantics.zoneAccent
    } else {
        MaterialTheme.colorScheme.primary
    }

    val githubStatusText = if (uiState.gitHubTokenVaultStatus.isConfigured) "Saved ✓" else "Optional"
    val githubStatusColor = if (uiState.gitHubTokenVaultStatus.isConfigured) {
        semantics.zoneAccent
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    SettingsHairlineGroup(
        title = "Connections & Setup",
        testTag = "settings_group_connections_setup",
    ) {
        SettingsConnectionStatusRow(
            title = "Health Connect",
            statusText = hcStatusText,
            statusColor = hcStatusColor,
            testTag = "settings_row_health_connect",
            onClick = { onOpenSheet(SettingsConnectionSheet.HEALTH_CONNECT) },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SettingsConnectionStatusRow(
            title = "Cloud Sync",
            statusText = cloudStatusText,
            statusColor = cloudStatusColor,
            testTag = "settings_row_cloud_sync",
            onClick = { onOpenSheet(SettingsConnectionSheet.CLOUD_SYNC) },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SettingsConnectionStatusRow(
            title = "Gemini AI Coach",
            statusText = aiStatusText,
            statusColor = aiStatusColor,
            testTag = "settings_row_ai_coach",
            onClick = { onOpenSheet(SettingsConnectionSheet.AI_COACH) },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SettingsConnectionStatusRow(
            title = "GitHub Feedback",
            statusText = githubStatusText,
            statusColor = githubStatusColor,
            testTag = "settings_row_github_feedback",
            onClick = { onOpenSheet(SettingsConnectionSheet.GITHUB_FEEDBACK) },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SettingsConnectionStatusRow(
            title = "Send Feedback / Report Bug",
            statusText = "",
            statusColor = MaterialTheme.colorScheme.onSurfaceVariant,
            testTag = "settings_row_send_feedback",
            onClick = onOpenFeedback,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        SettingsConnectionStatusRow(
            title = "Pixel Watch 3 + NRC Setup",
            statusText = "Guide",
            statusColor = MaterialTheme.colorScheme.onSurfaceVariant,
            testTag = "settings_row_watch_setup",
            onClick = { onOpenSheet(SettingsConnectionSheet.WATCH_SETUP) },
        )
    }
}

/**
 * Single crisp 1-line interactive row inside `Connections & Setup` showing a title, concise
 * status badge/label, and trailing chevron.
 *
 * @param title Row title.
 * @param statusText Short 1-line status text (e.g. `"7/7 ✓"`, `"Signed in ✓"`).
 * @param statusColor Semantic foreground color for [statusText].
 * @param testTag Compose UI test tag assigned to the row.
 * @param onClick Callback invoked when the row is tapped.
 */
@Composable
private fun SettingsConnectionStatusRow(
    title: String,
    statusText: String,
    statusColor: Color,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = ConnectionRowMinHeight)
            .clickable(onClick = onClick)
            .padding(
                horizontal = StatusRowHorizontalPadding,
                vertical = StatusRowVerticalPadding,
            )
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(FLEX_TEXT_WEIGHT),
        )
        if (statusText.isNotEmpty()) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelLarge,
                color = statusColor,
                maxLines = SINGLE_LINE,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Zone 2 lower and upper BPM threshold block inside `Training Targets`.
 *
 * @param settings Current [UserSettings] holding Zone 2 floor and ceiling BPM bounds.
 * @param onAdjustFloorBpm Callback invoked with a signed BPM step for the floor threshold.
 * @param onAdjustCeilingBpm Callback invoked with a signed BPM step for the ceiling threshold.
 * @param onResetZoneToDefault Callback invoked to restore `126–144 BPM` defaults.
 */
@Composable
private fun ZoneBandBlock(
    settings: UserSettings,
    onAdjustFloorBpm: (Int) -> Unit,
    onAdjustCeilingBpm: (Int) -> Unit,
    onResetZoneToDefault: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(BlockContentPadding),
        verticalArrangement = Arrangement.spacedBy(BlockInnerSpacing),
    ) {
        ZoneBandCardHeader(settings = settings)
        BpmControlRow(
            label = "Zone 2 Floor",
            bpmValue = settings.zone2FloorBpm,
            canDecrement = settings.zone2FloorBpm > UserSettings.MIN_BPM,
            canIncrement = settings.zone2FloorBpm < settings.zone2CeilingBpm - UserSettings.MIN_ZONE_GAP_BPM,
            minusTestTag = "floor_minus",
            plusTestTag = "floor_plus",
            onDecrement = { onAdjustFloorBpm(-SINGLE_BPM_STEP) },
            onIncrement = { onAdjustFloorBpm(SINGLE_BPM_STEP) },
        )
        BpmControlRow(
            label = "Zone 2 Ceiling",
            bpmValue = settings.zone2CeilingBpm,
            canDecrement = settings.zone2CeilingBpm > settings.zone2FloorBpm + UserSettings.MIN_ZONE_GAP_BPM,
            canIncrement = settings.zone2CeilingBpm < UserSettings.MAX_BPM,
            minusTestTag = "ceiling_minus",
            plusTestTag = "ceiling_plus",
            onDecrement = { onAdjustCeilingBpm(-SINGLE_BPM_STEP) },
            onIncrement = { onAdjustCeilingBpm(SINGLE_BPM_STEP) },
        )
        ZoneResetButton(onResetZoneToDefault = onResetZoneToDefault)
    }
}

/**
 * Hairline standalone wrapper preserved for callers referencing [ZoneBandSettingsCard].
 *
 * @param settings Current [UserSettings] holding Zone 2 floor and ceiling BPM bounds.
 * @param onAdjustFloorBpm Callback invoked with a signed BPM step for the floor threshold.
 * @param onAdjustCeilingBpm Callback invoked with a signed BPM step for the ceiling threshold.
 * @param onResetZoneToDefault Callback invoked to restore `126–144 BPM` defaults.
 * @param modifier Optional [Modifier] applied to the container.
 */
@Composable
fun ZoneBandSettingsCard(
    settings: UserSettings,
    onAdjustFloorBpm: (Int) -> Unit,
    onAdjustCeilingBpm: (Int) -> Unit,
    onResetZoneToDefault: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HairlineCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(HairlineStrokeWidth, MaterialTheme.colorScheme.outlineVariant),
    ) {
        ZoneBandBlock(settings, onAdjustFloorBpm, onAdjustCeilingBpm, onResetZoneToDefault)
    }
}

/**
 * Header inside [ZoneBandBlock] displaying the active BPM range and recovery ceiling hint.
 *
 * @param settings Current [UserSettings] used to format active and recovery BPM ceilings.
 */
@Composable
private fun ZoneBandCardHeader(settings: UserSettings) {
    Column(verticalArrangement = Arrangement.spacedBy(CompactTextSpacing)) {
        Text(
            text = "Zone 2 Heart-Rate Band",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Active window: ${settings.zone2FloorBpm}–${settings.zone2CeilingBpm} BPM " +
                "· Recovery ${recoveryCeilingBpm(settings)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * Full-width outlined button resetting Zone 2 bounds to `126–144 BPM`.
 *
 * @param onResetZoneToDefault Callback invoked when the user taps the reset button.
 */
@Composable
private fun ZoneResetButton(onResetZoneToDefault: () -> Unit) {
    OutlinedButton(
        onClick = onResetZoneToDefault,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .testTag("reset_zone_button"),
    ) {
        Icon(imageVector = Icons.Default.Refresh, contentDescription = null)
        Spacer(modifier = Modifier.width(ControlInlineSpacing))
        Text(
            text = "Reset (${UserSettings.DEFAULT_FLOOR_BPM}–${UserSettings.DEFAULT_CEILING_BPM} BPM)",
        )
    }
}

/**
 * Single heart-rate threshold row with accessible `-` and `+` stepper buttons.
 *
 * @param label Human-readable bound label (for example, `"Zone 2 Floor"`).
 * @param bpmValue Current heart-rate value in beats per minute.
 * @param canDecrement Whether the decrement button should be enabled.
 * @param canIncrement Whether the increment button should be enabled.
 * @param minusTestTag UI test tag attached to the decrement button.
 * @param plusTestTag UI test tag attached to the increment button.
 * @param onDecrement Callback invoked when the decrement button is pressed.
 * @param onIncrement Callback invoked when the increment button is pressed.
 * @param modifier Optional [Modifier] applied to the row.
 */
@Composable
fun BpmControlRow(
    label: String,
    bpmValue: Int,
    canDecrement: Boolean,
    canIncrement: Boolean,
    minusTestTag: String,
    plusTestTag: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
    ) {
        Column(modifier = Modifier.weight(FLEX_TEXT_WEIGHT)) {
            Text(text = label, style = MaterialTheme.typography.titleMedium)
            Text(
                text = "$bpmValue BPM",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StepperActionButton(label = "−1", enabled = canDecrement, testTag = minusTestTag, onClick = onDecrement)
        StepperActionButton(label = "+1", enabled = canIncrement, testTag = plusTestTag, onClick = onIncrement)
    }
}

/**
 * Compact outlined stepper button shared by BPM and weekly session goal controls.
 *
 * @param label Short button text such as `"−1"` or `"+1"`.
 * @param enabled Whether the stepper action is within valid physiological/goal bounds.
 * @param testTag Deterministic Compose UI test tag for automated verification.
 * @param onClick Callback executed when the button is tapped.
 */
@Composable
private fun StepperActionButton(
    label: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(
            horizontal = StepperHorizontalPadding,
            vertical = StepperVerticalPadding,
        ),
        modifier = Modifier
            .defaultMinSize(minWidth = TouchTargetMinHeight, minHeight = TouchTargetMinHeight)
            .testTag(testTag),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Aerobic Running Stage selector block inside `Training Targets`.
 *
 * @param activeStage Currently persisted [RunningStage].
 * @param onSelectRunningStage Callback invoked when a stage option button is tapped.
 */
@Composable
private fun RunningStageBlock(
    activeStage: RunningStage,
    onSelectRunningStage: (RunningStage) -> Unit,
) {
    Column(
        modifier = Modifier.padding(BlockContentPadding),
        verticalArrangement = Arrangement.spacedBy(BlockInnerSpacing),
    ) {
        Text(text = "Aerobic Running Stage", style = MaterialTheme.typography.titleLarge)
        Text(
            text = "Build to 60m continuous Zone 2 (< 5% drift), or switch to NRC 80/20 mode.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        StageSelectionButton(
            title = "1. Base Builder (→ 60m Z2)",
            selected = activeStage == RunningStage.BASE_BUILDER_60M,
            testTag = "stage_base_button",
            enforceMinVisualHeight = true,
            onClick = { onSelectRunningStage(RunningStage.BASE_BUILDER_60M) },
        )
        StageSelectionButton(
            title = "2. NRC Plan (80/20 Run Log)",
            selected = activeStage == RunningStage.NRC_PLAN_LOG,
            testTag = "stage_nrc_button",
            enforceMinVisualHeight = true,
            onClick = { onSelectRunningStage(RunningStage.NRC_PLAN_LOG) },
        )
    }
}

/**
 * Hairline standalone wrapper preserved for callers referencing [RunningStageSettingsCard].
 *
 * @param activeStage Currently persisted [RunningStage].
 * @param onSelectRunningStage Callback invoked when a stage option button is tapped.
 * @param modifier Optional [Modifier] applied to the container.
 */
@Composable
fun RunningStageSettingsCard(
    activeStage: RunningStage,
    onSelectRunningStage: (RunningStage) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HairlineCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(HairlineStrokeWidth, MaterialTheme.colorScheme.outlineVariant),
    ) {
        RunningStageBlock(activeStage, onSelectRunningStage)
    }
}

/**
 * Full-width selectable button representing one option without horizontal clipping.
 *
 * @param title Descriptive option label shown inside the button.
 * @param selected Whether this option is currently active.
 * @param testTag Compose UI test tag assigned to the button.
 * @param enforceMinVisualHeight Whether to enforce `48.dp` visual minimum height on the button pill.
 * @param onClick Callback invoked when this option is tapped.
 */
@Composable
private fun StageSelectionButton(
    title: String,
    selected: Boolean,
    testTag: String,
    enforceMinVisualHeight: Boolean = false,
    onClick: () -> Unit,
) {
    val buttonModifier = Modifier
        .fillMaxWidth()
        .let { base -> if (enforceMinVisualHeight) base.defaultMinSize(minHeight = TouchTargetMinHeight) else base }
        .testTag(testTag)
    if (selected) {
        Button(
            onClick = onClick,
            modifier = buttonModifier,
        ) {
            Icon(imageVector = Icons.Default.Check, contentDescription = null)
            Spacer(modifier = Modifier.width(ControlInlineSpacing))
            Text(text = title)
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = buttonModifier,
        ) {
            Text(text = title)
        }
    }
}

/**
 * Weekly hybrid workout target block (`3–6` combined run and strength sessions).
 *
 * @param weeklyGoalSessions Current target number of sessions per week.
 * @param onAdjustWeeklyGoal Callback invoked with a signed session step (`-1` or `+1`).
 */
@Composable
private fun WeeklyGoalBlock(
    weeklyGoalSessions: Int,
    onAdjustWeeklyGoal: (Int) -> Unit,
) {
    Column(
        modifier = Modifier.padding(BlockContentPadding),
        verticalArrangement = Arrangement.spacedBy(BlockInnerSpacing),
    ) {
        Text(text = "Weekly Hybrid Target", style = MaterialTheme.typography.titleLarge)
        WeeklyGoalControlRow(
            weeklyGoalSessions = weeklyGoalSessions,
            onAdjustWeeklyGoal = onAdjustWeeklyGoal,
        )
    }
}

/**
 * Hairline standalone wrapper preserved for callers referencing [WeeklyGoalSettingsCard].
 *
 * @param weeklyGoalSessions Current target number of sessions per week.
 * @param onAdjustWeeklyGoal Callback invoked with a signed session step (`-1` or `+1`).
 * @param modifier Optional [Modifier] applied to the container.
 */
@Composable
fun WeeklyGoalSettingsCard(
    weeklyGoalSessions: Int,
    onAdjustWeeklyGoal: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(HairlineCornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(HairlineStrokeWidth, MaterialTheme.colorScheme.outlineVariant),
    ) {
        WeeklyGoalBlock(weeklyGoalSessions, onAdjustWeeklyGoal)
    }
}

/**
 * Stepper row inside [WeeklyGoalBlock] displaying the weekly session target and `−1` / `+1` buttons.
 *
 * @param weeklyGoalSessions Current target number of sessions per week.
 * @param onAdjustWeeklyGoal Callback invoked with a signed session step (`-1` or `+1`).
 */
@Composable
private fun WeeklyGoalControlRow(
    weeklyGoalSessions: Int,
    onAdjustWeeklyGoal: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
    ) {
        Column(modifier = Modifier.weight(FLEX_TEXT_WEIGHT)) {
            Text(
                text = "$weeklyGoalSessions Workouts / Week",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "Combines Fitbit runs & logged strength (${UserSettings.MIN_WEEKLY_GOAL}–${UserSettings.MAX_WEEKLY_GOAL})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        StepperActionButton(
            label = "−1",
            enabled = weeklyGoalSessions > UserSettings.MIN_WEEKLY_GOAL,
            testTag = "goal_minus",
            onClick = { onAdjustWeeklyGoal(-SINGLE_SESSION_STEP) },
        )
        StepperActionButton(
            label = "+1",
            enabled = weeklyGoalSessions < UserSettings.MAX_WEEKLY_GOAL,
            testTag = "goal_plus",
            onClick = { onAdjustWeeklyGoal(SINGLE_SESSION_STEP) },
        )
    }
}

/**
 * Strength Swap Experience block inside `Gym & Timers`.
 *
 * @param activeMode Currently persisted [GymExperienceMode].
 * @param onSelectGymExperienceMode Callback invoked when the user chooses a mode option.
 */
@Composable
private fun GymExperienceModeBlock(
    activeMode: GymExperienceMode,
    onSelectGymExperienceMode: (GymExperienceMode) -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(BlockContentPadding)
            .testTag("gym_experience_mode_card"),
        verticalArrangement = Arrangement.spacedBy(BlockInnerSpacing),
    ) {
        Text(text = "Strength Swap Experience", style = MaterialTheme.typography.titleLarge)
        Text(
            text = if (activeMode == GymExperienceMode.BEGINNER) {
                "Beginner keeps ⇄ Swap focused on same-pattern movements and safe primary-muscle equivalents."
            } else {
                "Advanced unlocks cross-pattern muscle substitutes, full exercise library search, and custom swaps."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        StageSelectionButton(
            title = "Beginner (Curated Equivalents)",
            selected = activeMode == GymExperienceMode.BEGINNER,
            testTag = "gym_mode_beginner_button",
            enforceMinVisualHeight = true,
            onClick = { onSelectGymExperienceMode(GymExperienceMode.BEGINNER) },
        )
        StageSelectionButton(
            title = "Advanced (Extended Swap & Custom)",
            selected = activeMode == GymExperienceMode.ADVANCED,
            testTag = "gym_mode_advanced_button",
            enforceMinVisualHeight = true,
            onClick = { onSelectGymExperienceMode(GymExperienceMode.ADVANCED) },
        )
    }
}

/**
 * Rest & Circuit Timer Alerts block inside `Gym & Timers`, including the opt-in non-focus-stealing
 * 5-second countdown audio cue switch.
 *
 * @param fiveSecondAudioCueEnabled Current opt-in toggle state from [UserSettings].
 * @param onToggleFiveSecondAudioCue Callback invoked when the athlete toggles the 5-second cue.
 */
@Composable
private fun TimerAlertsBlock(
    fiveSecondAudioCueEnabled: Boolean,
    onToggleFiveSecondAudioCue: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .padding(BlockContentPadding)
            .testTag("timer_alerts_settings_card"),
        verticalArrangement = Arrangement.spacedBy(BlockInnerSpacing),
    ) {
        Text(
            text = "Rest & Circuit Timer Alerts",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Haptics-Only Timer • Zero Audio Focus — timers use haptics and visual alerts only so Spotify, podcasts, and NRC are never paused or ducked.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = TouchTargetMinHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
        ) {
            Column(
                modifier = Modifier.weight(FLEX_TEXT_WEIGHT),
                verticalArrangement = Arrangement.spacedBy(CompactTextSpacing),
            ) {
                Text(
                    text = "5-second timer audio cue (never pauses music)",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Plays a brief soft chime at 5s left on rest and circuit timers without pausing or ducking Spotify, podcasts, or NRC.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = fiveSecondAudioCueEnabled,
                onCheckedChange = onToggleFiveSecondAudioCue,
                modifier = Modifier
                    .defaultMinSize(minWidth = TouchTargetMinHeight, minHeight = TouchTargetMinHeight)
                    .testTag("timer_five_second_audio_cue_switch"),
            )
        }
    }
}

/**
 * Health Connect modal bottom sheet content displaying granted scope summary and action CTA.
 *
 * @param healthPermissions Current [HealthPermissionState] snapshot.
 * @param onHealthConnectAction Callback invoked to request permissions or open Health Connect.
 */
@Composable
private fun HealthConnectSheetContent(
    healthPermissions: HealthPermissionState,
    onHealthConnectAction: () -> Unit,
) {
    val semantics = FitThemeTokens.semanticColors
    val statusIcon = if (healthPermissions.allPermissionsGranted) Icons.Default.Check else Icons.Default.Warning
    val statusTint = if (healthPermissions.allPermissionsGranted) semantics.zoneAccent else semantics.cautionAccent
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
    ) {
        Icon(imageVector = statusIcon, contentDescription = null, tint = statusTint)
        Text(
            text = "Health Connect (${healthPermissions.grantedPermissions.size}/${healthPermissions.requiredPermissions.size} Granted)",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(FLEX_TEXT_WEIGHT),
        )
    }
    Text(
        text = formatHealthStatusDescription(healthPermissions),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Button(
        onClick = onHealthConnectAction,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .testTag("hc_action_button"),
    ) {
        Text(text = resolveHealthActionLabel(healthPermissions))
    }
}

/**
 * GitHub Feedback PAT modal bottom sheet content featuring encrypted `AndroidKeyStore` status,
 * Paste, Save Encrypted PAT, Clear, and direct feedback launcher.
 *
 * @param vaultStatus Non-sensitive [ApiKeyVaultStatus] reflecting GitHub PAT availability.
 * @param onSaveToken Callback encrypting and persisting a pasted GitHub PAT.
 * @param onClearToken Callback deleting any user-saved encrypted GitHub PAT.
 * @param onOpenFeedback Callback opening the global in-app Feedback & Bug Reporter sheet.
 */
@Composable
private fun GitHubFeedbackSheetContent(
    vaultStatus: ApiKeyVaultStatus,
    onSaveToken: (String) -> Unit,
    onClearToken: () -> Unit,
    onOpenFeedback: () -> Unit,
) {
    var tokenInput by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val semantics = FitThemeTokens.semanticColors

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
    ) {
        Icon(
            imageVector = Icons.Default.Lock,
            contentDescription = null,
            tint = semantics.coachAccent,
        )
        Text(text = "GitHub Feedback PAT", style = MaterialTheme.typography.titleLarge)
    }
    Text(
        text = when (vaultStatus.source) {
            ApiKeySource.ENCRYPTED_ON_DEVICE ->
                "Encrypted GitHub PAT saved (${vaultStatus.maskedTail}) via AndroidKeyStore."
            ApiKeySource.LOCAL_BUILD_CONFIG ->
                "Using local build GitHub PAT (${vaultStatus.maskedTail})."
            ApiKeySource.NOT_CONFIGURED ->
                "Offline Share Bundle ready; add a fine-grained GitHub PAT to file issues directly."
        },
        style = MaterialTheme.typography.bodySmall,
        color = if (vaultStatus.isConfigured) semantics.zoneAccent else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("github_feedback_status_label"),
    )
    OutlinedTextField(
        value = tokenInput,
        onValueChange = { tokenInput = it },
        label = { Text(text = "Fine-grained GitHub PAT (Issues + Contents)") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("github_feedback_token_input"),
    )
    GitHubFeedbackTokenActionRow(
        canSave = tokenInput.isNotBlank(),
        showClear = vaultStatus.source == ApiKeySource.ENCRYPTED_ON_DEVICE,
        onPasteClick = {
            val pasted = readClipboardPlainText(context)
            if (pasted.isNotEmpty()) {
                tokenInput = pasted
            }
        },
        onSaveClick = {
            val trimmed = tokenInput.trim()
            if (trimmed.isNotEmpty()) {
                focusManager.clearFocus()
                onSaveToken(trimmed)
                tokenInput = ""
            }
        },
        onClearClick = onClearToken,
    )
    OutlinedButton(
        onClick = onOpenFeedback,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = TouchTargetMinHeight)
            .testTag("settings_open_feedback_button"),
    ) {
        Text(text = "Send Feedback / Report Bug")
    }
}

/**
 * Wrapping action row pasting, saving, or clearing the encrypted GitHub Feedback PAT.
 *
 * @param canSave Whether `"Save Encrypted PAT"` is enabled for the current draft.
 * @param showClear Whether an encrypted on-device PAT is stored and can be cleared.
 * @param onPasteClick Callback pasting clipboard text into the PAT field.
 * @param onSaveClick Callback encrypting and storing the drafted PAT.
 * @param onClearClick Callback deleting the stored encrypted PAT.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GitHubFeedbackTokenActionRow(
    canSave: Boolean,
    showClear: Boolean,
    onPasteClick: () -> Unit,
    onSaveClick: () -> Unit,
    onClearClick: () -> Unit,
) {
    val buttonPadding = PaddingValues(
        horizontal = SheetActionHorizontalPadding,
        vertical = SheetActionVerticalPadding,
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
        verticalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
    ) {
        OutlinedButton(
            onClick = onPasteClick,
            contentPadding = buttonPadding,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("paste_github_feedback_token_button"),
        ) {
            Text(text = "Paste", maxLines = SINGLE_LINE)
        }
        Button(
            onClick = onSaveClick,
            enabled = canSave,
            contentPadding = buttonPadding,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("save_github_feedback_token_button"),
        ) {
            Text(text = "Save Encrypted PAT", maxLines = SINGLE_LINE)
        }
        if (showClear) {
            OutlinedButton(
                onClick = onClearClick,
                contentPadding = buttonPadding,
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("clear_github_feedback_token_button"),
            ) {
                Text(text = "Clear", maxLines = SINGLE_LINE)
            }
        }
    }
}

/**
 * Pixel Watch 3 + Nike Run Club setup checklist modal bottom sheet content.
 */
@Composable
private fun WatchSetupSheetContent() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
    ) {
        Icon(imageVector = Icons.Default.Info, contentDescription = null)
        Text(
            text = "Pixel Watch 3 + NRC Setup",
            style = MaterialTheme.typography.titleLarge,
        )
    }
    ChecklistItemRow(
        title = "1. Fitbit Exercise (Pixel Watch 3)",
        detail = "Set Custom HR Zone to match your Zone 2 BPM bounds, turn Voice Cues OFF, and keep Health Connect sync ON.",
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    ChecklistItemRow(
        title = "2. Nike Run Club (Pixel Phone)",
        detail = "Keep Guided Run coaching audio ON, and turn Health Connect write OFF to avoid duplicate runs.",
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    ChecklistItemRow(
        title = "3. Zero Audio Focus Guarantee",
        detail = "Fit never interrupts NRC, Spotify, or podcasts — all timers use haptics and visual cues only.",
    )
}

/**
 * Single numbered checklist item row inside [WatchSetupSheetContent].
 *
 * @param title Bold step heading.
 * @param detail Supporting setup instruction text.
 */
@Composable
private fun ChecklistItemRow(
    title: String,
    detail: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(CompactTextSpacing)) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Formats a clear human-readable explanation for [healthPermissions].
 *
 * @param healthPermissions Current [HealthPermissionState] snapshot.
 * @return Status summary string explaining readiness or next step.
 */
private fun formatHealthStatusDescription(healthPermissions: HealthPermissionState): String {
    return when {
        healthPermissions.availability == HealthConnectAvailability.UPDATE_REQUIRED ->
            "Health Connect needs an update from Google Play to sync Pixel Watch 3 runs."
        healthPermissions.availability == HealthConnectAvailability.NOT_SUPPORTED ->
            "Health Connect is unavailable on this device or requires installation."
        healthPermissions.allPermissionsGranted ->
            "Connected! Reading Fitbit run HR/speed streams and writing logged strength sessions."
        else ->
            "Grant Exercise, Heart Rate, Distance, and Speed access so completed Fitbit runs sync automatically."
    }
}

/**
 * Resolves the button label for Health Connect actions based on [healthPermissions].
 *
 * @param healthPermissions Current [HealthPermissionState] snapshot.
 * @return Action label string displayed on `"hc_action_button"`.
 */
private fun resolveHealthActionLabel(healthPermissions: HealthPermissionState): String {
    return when {
        healthPermissions.availability == HealthConnectAvailability.UPDATE_REQUIRED ->
            "Update Health Connect"
        healthPermissions.availability == HealthConnectAvailability.NOT_SUPPORTED ->
            "Install Health Connect"
        healthPermissions.allPermissionsGranted ->
            "Manage Health Connect"
        else ->
            "Grant Health Permissions"
    }
}

/**
 * Light-mode Pixel phone Compose Preview for [SettingsScreen].
 */
@Preview(
    name = "Settings Screen - Light",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun SettingsScreenLightPreview() {
    FitTheme(darkTheme = false) {
        Surface {
            SettingsScreen(
                uiState = SettingsUiState(
                    healthPermissions = HealthPermissionState(
                        availability = HealthConnectAvailability.AVAILABLE,
                        grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
                    ),
                    apiKeyVaultStatus = ApiKeyVaultStatus(
                        source = ApiKeySource.ENCRYPTED_ON_DEVICE,
                        maskedTail = "••••9A2F",
                    ),
                ),
                onAdjustFloorBpm = {},
                onAdjustCeilingBpm = {},
                onResetZoneToDefault = {},
                onSelectRunningStage = {},
                onAdjustWeeklyGoal = {},
                onHealthConnectAction = {},
            )
        }
    }
}

/**
 * Dark-mode Pixel phone Compose Preview for [SettingsScreen].
 */
@Preview(
    name = "Settings Screen - Dark",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun SettingsScreenDarkPreview() {
    FitTheme(darkTheme = true) {
        Surface {
            SettingsScreen(
                uiState = SettingsUiState(
                    settings = UserSettings(runningStage = RunningStage.NRC_PLAN_LOG),
                    healthPermissions = HealthPermissionState(
                        availability = HealthConnectAvailability.AVAILABLE,
                        grantedPermissions = emptySet(),
                    ),
                ),
                onAdjustFloorBpm = {},
                onAdjustCeilingBpm = {},
                onResetZoneToDefault = {},
                onSelectRunningStage = {},
                onAdjustWeeklyGoal = {},
                onHealthConnectAction = {},
            )
        }
    }
}
