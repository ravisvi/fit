package com.ravi.fit.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.settings.recoveryCeilingBpm
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.ui.theme.FitTheme

/** Horizontal padding around the scrollable settings list. */
private val ScreenPadding = 16.dp

/** Vertical gap between modular settings cards. */
private val CardListSpacing = 12.dp

/** Internal padding inside each settings card. */
private val CardContentPadding = 14.dp

/** Vertical spacing between elements inside a card. */
private val CardInnerSpacing = 10.dp

/** Compact vertical spacing between paired labels and captions. */
private val CompactTextSpacing = 4.dp

/** Spacing between stepper buttons and inline icons. */
private val ControlInlineSpacing = 8.dp

/** Horizontal padding inside compact stepper buttons. */
private val StepperHorizontalPadding = 14.dp

/** Vertical padding inside compact stepper buttons. */
private val StepperVerticalPadding = 8.dp

/** Minimum accessible touch target height for collapsible toggles and primary buttons. */
private val TouchTargetMinHeight = 48.dp

/** Single-BPM increment/decrement delta for Zone 2 stepper buttons. */
private const val SINGLE_BPM_STEP = 1

/** Single-session increment/decrement delta for the weekly goal stepper. */
private const val SINGLE_SESSION_STEP = 1

/** Full weight share for flexible text columns inside horizontal rows. */
private const val FLEX_TEXT_WEIGHT = 1f

/** Pixel phone viewport width in dp used by Compose Previews. */
private const val PREVIEW_WIDTH_DP = 411

/** Pixel phone viewport height in dp used by Compose Previews. */
private const val PREVIEW_HEIGHT_DP = 891

/**
 * Scrollable Phase 1 Settings screen exposing Zone 2 heart-rate controls, running stage selection,
 * weekly adherence target, Health Connect status, and the Fitbit + NRC setup checklist.
 *
 * @param uiState Current [SettingsUiState] snapshot rendered by the cards.
 * @param onAdjustFloorBpm Callback invoked with a signed BPM delta to adjust the Zone 2 floor.
 * @param onAdjustCeilingBpm Callback invoked with a signed BPM delta to adjust the Zone 2 ceiling.
 * @param onResetZoneToDefault Callback invoked to reset Zone 2 bounds to `126–144 BPM`.
 * @param onSelectRunningStage Callback invoked when the user switches [RunningStage].
 * @param onAdjustWeeklyGoal Callback invoked with a signed session delta for the weekly goal.
 * @param onHealthConnectAction Callback invoked to request permissions or open Health Connect.
 * @param onSelectCoachModel Callback invoked when switching the Cloud Gemini model preset.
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
 * @param modifier Optional [Modifier] applied to the scrollable root container.
 */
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
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(ScreenPadding)
            .testTag("settings_scroll_column"),
        verticalArrangement = Arrangement.spacedBy(CardListSpacing),
    ) {
        SettingsScreenHeader()
        TrainingParametersSection(
            settings = uiState.settings,
            onAdjustFloorBpm = onAdjustFloorBpm,
            onAdjustCeilingBpm = onAdjustCeilingBpm,
            onResetZoneToDefault = onResetZoneToDefault,
            onSelectRunningStage = onSelectRunningStage,
            onAdjustWeeklyGoal = onAdjustWeeklyGoal,
        )
        HealthConnectSettingsCard(uiState.healthPermissions, onHealthConnectAction)
        TimerAlertsSettingsCard(
            fiveSecondAudioCueEnabled = uiState.settings.timerFiveSecondAudioCueEnabled,
            onToggleFiveSecondAudioCue = onSetTimerFiveSecondAudioCueEnabled,
        )
        AiCoachSettingsCard(
            vaultStatus = uiState.apiKeyVaultStatus,
            activeModel = uiState.settings.coachModel,
            athleteProfileSummary = uiState.settings.athleteProfileSummary,
            onSelectCoachModel = onSelectCoachModel,
            onSaveApiKey = onSaveGeminiApiKey,
            onClearApiKey = onClearGeminiApiKey,
            onSaveAthleteProfile = onSaveAthleteProfile,
        )
        GymExperienceModeSettingsCard(
            activeMode = uiState.settings.gymExperienceMode,
            onSelectGymExperienceMode = onSelectGymExperienceMode,
        )
        FitbitNrcChecklistCard()
        CloudSyncSettingsCard(
            cloudSync = uiState.cloudSync,
            onSignInWithGoogle = onSignInWithGoogle,
            onSyncNow = onSyncCloudNow,
            onSignOut = onSignOutFromCloud,
        )
        GitHubFeedbackSettingsCard(
            vaultStatus = uiState.gitHubTokenVaultStatus,
            onSaveToken = onSaveGitHubFeedbackToken,
            onClearToken = onClearGitHubFeedbackToken,
            onOpenFeedback = onOpenFeedback,
        )
    }
}

/**
 * Renders the three core training preference cards (Zone 2 BPM, Running Stage, and Weekly Goal).
 *
 * @param settings Current [UserSettings] snapshot.
 * @param onAdjustFloorBpm Callback invoked to adjust Zone 2 floor BPM.
 * @param onAdjustCeilingBpm Callback invoked to adjust Zone 2 ceiling BPM.
 * @param onResetZoneToDefault Callback invoked to reset Zone 2 bounds to default.
 * @param onSelectRunningStage Callback invoked when switching [RunningStage].
 * @param onAdjustWeeklyGoal Callback invoked to adjust the weekly session target.
 */
@Composable
private fun TrainingParametersSection(
    settings: UserSettings,
    onAdjustFloorBpm: (Int) -> Unit,
    onAdjustCeilingBpm: (Int) -> Unit,
    onResetZoneToDefault: () -> Unit,
    onSelectRunningStage: (RunningStage) -> Unit,
    onAdjustWeeklyGoal: (Int) -> Unit,
) {
    ZoneBandSettingsCard(settings, onAdjustFloorBpm, onAdjustCeilingBpm, onResetZoneToDefault)
    RunningStageSettingsCard(settings.runningStage, onSelectRunningStage)
    WeeklyGoalSettingsCard(settings.weeklyGoalSessions, onAdjustWeeklyGoal)
}

/**
 * Top title and subtitle introducing the training and sync configuration screen.
 */
@Composable
private fun SettingsScreenHeader() {
    Column(verticalArrangement = Arrangement.spacedBy(CompactTextSpacing)) {
        Text(
            text = "Training & Sync Settings",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Zone 2, running stage & Watch sync.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Card configuring the user's Zone 2 lower and upper BPM thresholds and default reset action.
 *
 * @param settings Current [UserSettings] holding Zone 2 floor and ceiling BPM bounds.
 * @param onAdjustFloorBpm Callback invoked with a signed BPM step for the floor threshold.
 * @param onAdjustCeilingBpm Callback invoked with a signed BPM step for the ceiling threshold.
 * @param onResetZoneToDefault Callback invoked to restore `126–144 BPM` defaults.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun ZoneBandSettingsCard(
    settings: UserSettings,
    onAdjustFloorBpm: (Int) -> Unit,
    onAdjustCeilingBpm: (Int) -> Unit,
    onResetZoneToDefault: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardContentPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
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
}

/**
 * Header inside [ZoneBandSettingsCard] displaying the active BPM range and recovery ceiling hint.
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
        modifier = Modifier.testTag(testTag),
    ) {
        Text(text = label, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Card allowing the user to switch between Stage 1 (60-Min Base Builder) and Stage 2 (NRC Plan Mode).
 *
 * @param activeStage Currently persisted [RunningStage].
 * @param onSelectRunningStage Callback invoked when a stage option button is tapped.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun RunningStageSettingsCard(
    activeStage: RunningStage,
    onSelectRunningStage: (RunningStage) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardContentPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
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
                onClick = { onSelectRunningStage(RunningStage.BASE_BUILDER_60M) },
            )
            StageSelectionButton(
                title = "2. NRC Plan (80/20 Run Log)",
                selected = activeStage == RunningStage.NRC_PLAN_LOG,
                testTag = "stage_nrc_button",
                onClick = { onSelectRunningStage(RunningStage.NRC_PLAN_LOG) },
            )
        }
    }
}

/**
 * Full-width selectable button representing one [RunningStage] option without horizontal clipping.
 *
 * @param title Descriptive stage label shown inside the button.
 * @param selected Whether this stage is currently active.
 * @param testTag Compose UI test tag assigned to the button.
 * @param enforceMinVisualHeight Whether to enforce `48.dp` visual minimum height on the button pill.
 * @param onClick Callback invoked when this stage option is tapped.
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
 * Card configuring the weekly hybrid workout goal (`3–6` combined run and strength sessions).
 *
 * @param weeklyGoalSessions Current target number of sessions per week.
 * @param onAdjustWeeklyGoal Callback invoked with a signed session step (`-1` or `+1`).
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun WeeklyGoalSettingsCard(
    weeklyGoalSessions: Int,
    onAdjustWeeklyGoal: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardContentPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            Text(text = "Weekly Hybrid Target", style = MaterialTheme.typography.titleLarge)
            WeeklyGoalControlRow(
                weeklyGoalSessions = weeklyGoalSessions,
                onAdjustWeeklyGoal = onAdjustWeeklyGoal,
            )
        }
    }
}

/**
 * Stepper row inside [WeeklyGoalSettingsCard] displaying the weekly session target and `−1` / `+1` buttons.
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
 * Card summarizing Android Health Connect availability, permission progress, and primary action.
 *
 * @param healthPermissions Current [HealthPermissionState] snapshot.
 * @param onHealthConnectAction Callback invoked to request permissions or launch Health Connect.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun HealthConnectSettingsCard(
    healthPermissions: HealthPermissionState,
    onHealthConnectAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var hcDetailsExpanded by rememberSaveable(healthPermissions.allPermissionsGranted) {
        mutableStateOf(!healthPermissions.allPermissionsGranted)
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardContentPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            HealthConnectStatusHeader(
                healthPermissions = healthPermissions,
                hcDetailsExpanded = hcDetailsExpanded,
                onToggleDetails = { hcDetailsExpanded = !hcDetailsExpanded },
            )
            if (!healthPermissions.allPermissionsGranted || hcDetailsExpanded) {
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
        }
    }
}

/**
 * Header row inside [HealthConnectSettingsCard] pairing a status icon with the granted count
 * and a collapsible `"Manage"` / `"Hide"` toggle when all Health Connect permissions are active.
 *
 * @param healthPermissions Current [HealthPermissionState] snapshot.
 * @param hcDetailsExpanded Whether the permission details and action button are expanded.
 * @param onToggleDetails Callback toggling detail visibility when all permissions are granted.
 */
@Composable
private fun HealthConnectStatusHeader(
    healthPermissions: HealthPermissionState,
    hcDetailsExpanded: Boolean,
    onToggleDetails: () -> Unit,
) {
    val statusIcon = if (healthPermissions.allPermissionsGranted) {
        Icons.Default.Check
    } else {
        Icons.Default.Warning
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
    ) {
        Icon(
            imageVector = statusIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(
            modifier = Modifier.weight(FLEX_TEXT_WEIGHT),
            verticalArrangement = Arrangement.spacedBy(CompactTextSpacing),
        ) {
            Text(
                text = "Health Connect (${healthPermissions.grantedPermissions.size}/${healthPermissions.requiredPermissions.size} Granted)",
                style = MaterialTheme.typography.titleLarge,
            )
            if (healthPermissions.allPermissionsGranted && !hcDetailsExpanded) {
                Text(
                    text = "Connected ✓",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (healthPermissions.allPermissionsGranted) {
            TextButton(
                onClick = onToggleDetails,
                modifier = Modifier
                    .defaultMinSize(minHeight = TouchTargetMinHeight)
                    .testTag("toggle_hc_details_button"),
            ) {
                Text(text = if (hcDetailsExpanded) "Hide" else "Manage")
            }
        }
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
 * Resolves the button label for [HealthConnectSettingsCard] based on [healthPermissions].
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
 * Card configuring rest and circuit timer alerts, including the opt-in non-focus-stealing
 * 5-second countdown audio cue.
 *
 * @param fiveSecondAudioCueEnabled Current opt-in toggle state from [UserSettings].
 * @param onToggleFiveSecondAudioCue Callback invoked when the athlete toggles the 5-second cue.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun TimerAlertsSettingsCard(
    fiveSecondAudioCueEnabled: Boolean,
    onToggleFiveSecondAudioCue: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("timer_alerts_settings_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardContentPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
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
}

/**
 * Card allowing the athlete to toggle strength exercise substitution (`⇄ Swap`) between
 * [GymExperienceMode.BEGINNER] (curated safe equivalents) and [GymExperienceMode.ADVANCED]
 * (extended cross-pattern substitutes, full-library search, and custom swap creation).
 *
 * @param activeMode Currently persisted [GymExperienceMode].
 * @param onSelectGymExperienceMode Callback invoked when the user chooses a mode option.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun GymExperienceModeSettingsCard(
    activeMode: GymExperienceMode,
    onSelectGymExperienceMode: (GymExperienceMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("gym_experience_mode_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier.padding(CardContentPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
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
}

/**
 * Collapsible Settings card managing the encrypted on-device GitHub PAT (`AndroidKeyStore`) for
 * direct in-app bug/feedback reporting plus a direct button to open `FeedbackSheet`.
 *
 * @param vaultStatus Non-sensitive [ApiKeyVaultStatus] reflecting GitHub PAT availability.
 * @param onSaveToken Callback encrypting and persisting a pasted GitHub PAT.
 * @param onClearToken Callback deleting any user-saved encrypted GitHub PAT.
 * @param onOpenFeedback Callback opening the global in-app Feedback & Bug Reporter sheet.
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun GitHubFeedbackSettingsCard(
    vaultStatus: ApiKeyVaultStatus,
    onSaveToken: (String) -> Unit,
    onClearToken: () -> Unit,
    onOpenFeedback: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var tokenInput by rememberSaveable { mutableStateOf("") }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("github_feedback_settings_card"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(CardContentPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
            ) {
                Column(modifier = Modifier.weight(FLEX_TEXT_WEIGHT)) {
                    Text(text = "In-App Feedback & Bug Reporter", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = when (vaultStatus.source) {
                            ApiKeySource.ENCRYPTED_ON_DEVICE ->
                                "Encrypted GitHub PAT saved (${vaultStatus.maskedTail})."
                            ApiKeySource.LOCAL_BUILD_CONFIG ->
                                "Using local build GitHub PAT (${vaultStatus.maskedTail})."
                            ApiKeySource.NOT_CONFIGURED ->
                                "Offline Share Bundle ready; add a GitHub PAT to file issues directly."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier
                        .defaultMinSize(minHeight = TouchTargetMinHeight)
                        .testTag("toggle_github_feedback_settings"),
                ) {
                    Text(text = if (expanded) "Hide" else "Setup")
                }
            }
            if (expanded) {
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
                ) {
                    Button(
                        onClick = {
                            onSaveToken(tokenInput)
                            tokenInput = ""
                        },
                        enabled = tokenInput.isNotBlank(),
                        modifier = Modifier
                            .weight(FLEX_TEXT_WEIGHT)
                            .defaultMinSize(minHeight = TouchTargetMinHeight)
                            .testTag("save_github_feedback_token_button"),
                    ) {
                        Text(text = "Save Encrypted PAT")
                    }
                    if (vaultStatus.source == ApiKeySource.ENCRYPTED_ON_DEVICE) {
                        OutlinedButton(
                            onClick = onClearToken,
                            modifier = Modifier
                                .defaultMinSize(minHeight = TouchTargetMinHeight)
                                .testTag("clear_github_feedback_token_button"),
                        ) {
                            Text(text = "Clear")
                        }
                    }
                }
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
        }
    }
}

/**
 * Guidance card summarizing the zero-duplicate-workout and zero-audio-focus setup across
 * Pixel Watch 3 (Fitbit), Nike Run Club, and Fit.
 *
 * @param modifier Optional [Modifier] applied to the card container.
 */
@Composable
fun FitbitNrcChecklistCard(modifier: Modifier = Modifier) {
    var checklistExpanded by rememberSaveable { mutableStateOf(false) }
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            modifier = Modifier.padding(CardContentPadding),
            verticalArrangement = Arrangement.spacedBy(CardInnerSpacing),
        ) {
            FitbitNrcChecklistHeader(
                expanded = checklistExpanded,
                onToggleExpanded = { checklistExpanded = !checklistExpanded },
            )
            if (checklistExpanded) {
                ChecklistItemRow(
                    title = "1. Fitbit Exercise (Pixel Watch 3)",
                    detail = "Set Custom HR Zone to match your Zone 2 BPM bounds, turn Voice Cues OFF, and keep Health Connect sync ON.",
                )
                HorizontalDivider()
                ChecklistItemRow(
                    title = "2. Nike Run Club (Pixel Phone)",
                    detail = "Keep Guided Run coaching audio ON, and turn Health Connect write OFF to avoid duplicate runs.",
                )
                HorizontalDivider()
                ChecklistItemRow(
                    title = "3. Zero Audio Focus Guarantee",
                    detail = "Fit never interrupts NRC, Spotify, or podcasts — all timers use haptics and visual cues only.",
                )
            }
        }
    }
}

/**
 * Header row inside [FitbitNrcChecklistCard] pairing the setup guide title with a collapsible
 * `"Guide"` / `"Hide"` button.
 *
 * @param expanded Whether the three watch + NRC checklist items are currently visible.
 * @param onToggleExpanded Callback toggling the checklist expansion state.
 */
@Composable
private fun FitbitNrcChecklistHeader(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ControlInlineSpacing),
    ) {
        Icon(imageVector = Icons.Default.Info, contentDescription = null)
        Text(
            text = "Pixel Watch 3 + NRC Setup",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(FLEX_TEXT_WEIGHT),
        )
        TextButton(
            onClick = onToggleExpanded,
            modifier = Modifier
                .defaultMinSize(minHeight = TouchTargetMinHeight)
                .testTag("toggle_watch_setup_checklist"),
        ) {
            Text(text = if (expanded) "Hide" else "Guide")
        }
    }
}

/**
 * Single numbered checklist item row inside [FitbitNrcChecklistCard].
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
