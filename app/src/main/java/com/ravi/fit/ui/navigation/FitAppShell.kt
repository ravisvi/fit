package com.ravi.fit.ui.navigation

import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ravi.fit.BuildConfig
import com.ravi.fit.R
import com.ravi.fit.data.feedback.DiagnosticLogBuffer
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.coach.CrossModalBodyNote
import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.NextRunFocusCue
import com.ravi.fit.domain.coach.NextRunFocusEngine
import com.ravi.fit.domain.coach.PreRunBriefing
import com.ravi.fit.domain.coach.ProposedStrengthSwap
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.StrengthExerciseCoachSummary
import com.ravi.fit.domain.coach.StrengthSetCoachSummary
import com.ravi.fit.domain.coach.WorkoutCoachContext
import com.ravi.fit.domain.feedback.FeedbackAppContext
import com.ravi.fit.domain.feedback.FeedbackDraft
import com.ravi.fit.domain.feedback.FeedbackSubmitResult
import com.ravi.fit.domain.hybrid.HybridReadinessAnalyzer
import com.ravi.fit.domain.hybrid.HybridTodaySummary
import com.ravi.fit.domain.hybrid.LowerBodyFatigueWarning
import com.ravi.fit.domain.strength.ActiveWorkoutSession
import com.ravi.fit.domain.strength.CompletedStrengthWorkoutSummary
import com.ravi.fit.domain.strength.LoggedStrengthSet
import com.ravi.fit.domain.strength.StrengthHubViewState
import com.ravi.fit.domain.strength.WorkoutTemplate
import com.ravi.fit.ui.coach.CoachUiState
import com.ravi.fit.ui.coach.CoachViewModel
import com.ravi.fit.ui.coach.WorkoutCoachCard
import com.ravi.fit.ui.feedback.FeedbackSheet
import com.ravi.fit.ui.feedback.WindowScreenshotCapturer
import com.ravi.fit.ui.runs.RunDetailScreen
import com.ravi.fit.ui.runs.RunsScreen
import com.ravi.fit.ui.runs.RunsUiState
import com.ravi.fit.ui.runs.RunsViewModel
import com.ravi.fit.ui.settings.SettingsScreen
import com.ravi.fit.ui.settings.SettingsUiState
import com.ravi.fit.ui.settings.SettingsViewModel
import com.ravi.fit.ui.strength.ActiveStrengthScreen
import com.ravi.fit.ui.strength.StrengthHubScreen
import com.ravi.fit.ui.strength.StrengthLoggerCallbacks
import com.ravi.fit.ui.strength.StrengthViewModel
import com.ravi.fit.ui.strength.TemplateStudioCallbacks
import com.ravi.fit.ui.strength.TemplateStudioScreen
import com.ravi.fit.ui.theme.FitTheme
import com.ravi.fit.ui.theme.FitThemeTokens
import com.ravi.fit.ui.today.TodayScreen
import kotlinx.coroutines.launch

/** Horizontal outer margin around the compact top Health Connect banner. */
private val BannerHorizontalMargin = 16.dp

/** Vertical outer margin around the compact top Health Connect banner. */
private val BannerVerticalMargin = 8.dp

/** Internal padding inside the Health Connect banner container. */
private val BannerInnerPadding = 12.dp

/** Corner radius for the Health Connect banner card. */
private val BannerCornerRadius = 14.dp

/** Spacing between icon, text, and button inside the Health Connect banner. */
private val BannerItemSpacing = 10.dp

/** Horizontal padding inside the compact banner CTA button. */
private val BannerButtonHorizontalPadding = 12.dp

/** Vertical padding inside the compact banner CTA button. */
private val BannerButtonVerticalPadding = 6.dp

/** Padding around the fallback container when a requested run detail session cannot be found. */
private val FallbackScreenPadding = 24.dp

/** Vertical spacing inside the missing-run fallback container. */
private val FallbackItemSpacing = 12.dp

/** Minimum height (`48.dp`) enforced on finish-guardrail dialog buttons. */
private val DialogButtonMinHeight = 48.dp

/** Full layout weight assigned to primary flexible content regions. */
private const val CONTENT_FILL_WEIGHT = 1f

/** Pixel phone viewport width in dp used by Compose Previews. */
private const val PREVIEW_WIDTH_DP = 411

/** Pixel phone viewport height in dp used by Compose Previews. */
private const val PREVIEW_HEIGHT_DP = 891

/** Default duration in seconds used for template-level Strength Coach planning queries. */
private const val TEMPLATE_COACH_DURATION_SECONDS = 2_700L

/** Default first-set ordinal used for template-level Strength Coach planning queries. */
private const val TEMPLATE_COACH_FIRST_SET_NUMBER = 1

/** Default placeholder load in pounds used for template-level Strength Coach planning queries. */
private const val TEMPLATE_COACH_PLACEHOLDER_WEIGHT_LBS = 0.0

/** Default top-set repetition target used for Strength Coach planning queries. */
private const val TEMPLATE_COACH_TARGET_REPS = 5

/** Default RIR target (`2`) used for Strength Coach planning queries. */
private const val TEMPLATE_COACH_TARGET_RIR = 2

/** Fallback epoch timestamp when no synced run or strength session is present. */
private const val NO_WORKOUT_TIMESTAMP_MILLIS = 0L

/** First template index offset used when rotating to the next recommended workout. */
private const val FIRST_TEMPLATE_INDEX = 0

/** Single-step rotation increment used to pick the next recommended template. */
private const val NEXT_TEMPLATE_STEP = 1

/**
 * Bundles Cloud Gemini AI Coach state and Settings callbacks passed through [FitAppShell] so
 * call sites remain backwards-compatible and composable signatures stay concise.
 *
 * @property coachUiState Reactive [CoachUiState] containing threads, loading flags, and key status.
 * @property onAskCoach Callback invoked with `(context, prompt)` when asking the AI Coach.
 * @property onClearCoachThread Callback invoked to clear a workout's persisted coach thread.
 * @property onRetryCoachPrompt Callback invoked to retry the last failed prompt for a workout.
 * @property onDismissCoachError Callback invoked to dismiss a transient coach error banner.
 * @property onShareText Callback invoked to launch `ACTION_SEND` for personal Gemini app handoff.
 * @property onSelectCoachModel Callback invoked when switching [GeminiCoachModel] in Settings.
 * @property onSaveGeminiApiKey Callback invoked to encrypt and save a Gemini API key in Settings.
 * @property onClearGeminiApiKey Callback invoked to delete a stored on-device Gemini API key.
 * @property onSaveAthleteProfile Callback invoked to persist personal athlete profile context.
 * @property onSetTimerFiveSecondAudioCueEnabled Callback invoked to toggle the 5-second timer audio cue.
 * @property strengthViewState Reactive [StrengthHubViewState] driving templates, active lift, and history.
 * @property strengthCallbacks [StrengthLoggerCallbacks] forwarding set, swap, timer, tailor, and finish actions.
 * @property onAcceptProposedRunFocus Callback invoked when the athlete confirms a proposed pre-run focus update.
 * @property onAcceptProposedStrengthSwap Callback invoked when the athlete confirms a proposed exercise swap.
 * @property onSaveBodyNote Callback invoked when the athlete confirms saving a 7-day cross-modal body note.
 * @property onDismissRunCue Callback invoked with `sourceSessionId` when dismissing the active pre-run cue.
 * @property onUndoDismissRunCue Callback invoked with `sourceSessionId` when undoing a dismissed pre-run cue.
 * @property onReopenCompletedWorkout Callback invoked with `sessionId` to reopen a recently completed lift.
 * @property onSelectGymExperienceMode Callback invoked when switching [GymExperienceMode] in Settings.
 * @property onSaveGitHubFeedbackToken Callback invoked to encrypt and store a GitHub PAT in Settings.
 * @property onClearGitHubFeedbackToken Callback invoked to clear a stored encrypted GitHub PAT in Settings.
 * @property onOpenFeedback Optional callback opening the global in-app Feedback & Bug Reporter sheet.
 * @property onSignInWithGoogle Callback launching Google Sign-In for optional Firebase Cloud Sync.
 * @property onSyncCloudNow Callback triggering an immediate bidirectional Firestore sync pass.
 * @property onSignOutFromCloud Callback signing out of Firebase without wiping local Room data.
 */
data class ShellCoachCallbacks(
    val coachUiState: CoachUiState = CoachUiState(),
    val onAskCoach: (WorkoutCoachContext, String) -> Unit = { _, _ -> },
    val onClearCoachThread: (WorkoutCoachContext) -> Unit = {},
    val onRetryCoachPrompt: (WorkoutCoachContext) -> Unit = {},
    val onDismissCoachError: (WorkoutCoachContext) -> Unit = {},
    val onShareText: (String) -> Unit = {},
    val onSelectCoachModel: (GeminiCoachModel) -> Unit = {},
    val onSaveGeminiApiKey: (String) -> Unit = {},
    val onClearGeminiApiKey: () -> Unit = {},
    val onSaveAthleteProfile: (String) -> Unit = {},
    val onSetTimerFiveSecondAudioCueEnabled: (Boolean) -> Unit = {},
    val strengthViewState: StrengthHubViewState = StrengthHubViewState(),
    val strengthCallbacks: StrengthLoggerCallbacks = StrengthLoggerCallbacks(),
    val onAcceptProposedRunFocus: (NextRunFocusCue) -> Unit = {},
    val onAcceptProposedStrengthSwap: (ProposedStrengthSwap) -> Unit = {},
    val onSaveBodyNote: (CrossModalBodyNote) -> Unit = {},
    val onDismissRunCue: (String) -> Unit = {},
    val onUndoDismissRunCue: (String) -> Unit = {},
    val onReopenCompletedWorkout: (String) -> Unit = {},
    val onSelectGymExperienceMode: (GymExperienceMode) -> Unit = {},
    val onSaveGitHubFeedbackToken: (String) -> Unit = {},
    val onClearGitHubFeedbackToken: () -> Unit = {},
    val onOpenFeedback: (() -> Unit)? = null,
    val onSignInWithGoogle: () -> Unit = {},
    val onSyncCloudNow: () -> Unit = {},
    val onSignOutFromCloud: () -> Unit = {},
)

/**
 * Stateful root composable binding [SettingsViewModel], optional [RunsViewModel], optional
 * [CoachViewModel], and optional [StrengthViewModel] state and actions to [FitAppShell].
 *
 * @param viewModel [SettingsViewModel] managing persisted settings, Health Connect, and key vault.
 * @param onRequestHealthPermissions Callback invoked with current [HealthPermissionState] to launch permissions or settings.
 * @param runsViewModel Optional [RunsViewModel] driving synced runs, aerobic progression, and annotations.
 * @param coachViewModel Optional [CoachViewModel] driving Running & Strength Cloud Gemini coaching.
 * @param strengthViewModel Optional [StrengthViewModel] driving the Phase 5 Strength & Circuit logger.
 * @param onLaunchNrc Callback invoked when the user triggers a 1-tap Nike Run Club launch.
 * @param onShareText Callback invoked when sharing a workout brief to the Google Gemini app.
 * @param onSignInWithGoogle Callback launching Google Sign-In via the host Activity context.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds for readiness and elapsed timers.
 * @param diagnosticLogBuffer Optional bounded [DiagnosticLogBuffer] capturing sanitized app events.
 * @param onSubmitFeedback Suspending callback submitting an in-app [FeedbackDraft] to GitHub Issues.
 * @param onShareFeedbackBundle Fallback callback launching Android Share Sheet with diagnostics + optional PNG.
 * @param modifier Optional [Modifier] applied to the application shell.
 */
@Composable
fun FitApp(
    viewModel: SettingsViewModel,
    onRequestHealthPermissions: (HealthPermissionState) -> Unit,
    runsViewModel: RunsViewModel? = null,
    coachViewModel: CoachViewModel? = null,
    strengthViewModel: StrengthViewModel? = null,
    onLaunchNrc: () -> Unit = {},
    onShareText: (String) -> Unit = {},
    onSignInWithGoogle: () -> Unit = {},
    clockMillis: () -> Long = System::currentTimeMillis,
    diagnosticLogBuffer: DiagnosticLogBuffer? = null,
    onSubmitFeedback: suspend (FeedbackDraft) -> FeedbackSubmitResult = {
        FeedbackSubmitResult.FallbackRequired("Configure a GitHub token in Settings or tap Share Diagnostic Bundle.")
    },
    onShareFeedbackBundle: (String, ByteArray?) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val runsUiState = observeRunsUiState(runsViewModel)
    val coachCallbacks = buildShellCoachCallbacks(
        viewModel = viewModel,
        coachUiState = observeCoachUiState(coachViewModel),
        strengthViewState = observeStrengthUiState(strengthViewModel),
        coachViewModel = coachViewModel,
        strengthViewModel = strengthViewModel,
        onShareText = onShareText,
        onSignInWithGoogle = onSignInWithGoogle,
    )
    FitAppShell(
        uiState = uiState,
        onAdjustFloorBpm = viewModel::adjustFloorBpm,
        onAdjustCeilingBpm = viewModel::adjustCeilingBpm,
        onResetZoneToDefault = viewModel::resetZoneToDefault,
        onSelectRunningStage = viewModel::selectRunningStage,
        onAdjustWeeklyGoal = viewModel::adjustWeeklyGoal,
        onHealthConnectAction = { onRequestHealthPermissions(uiState.healthPermissions) },
        runsUiState = runsUiState,
        onLaunchNrc = onLaunchNrc,
        onSyncRuns = { runsViewModel?.syncRuns() },
        onSaveRunAnnotation = { id, tag, notes -> runsViewModel?.saveRunAnnotation(id, tag, notes) },
        coachCallbacks = coachCallbacks,
        clockMillis = clockMillis,
        diagnosticLogBuffer = diagnosticLogBuffer,
        onSubmitFeedback = onSubmitFeedback,
        onShareFeedbackBundle = onShareFeedbackBundle,
        modifier = modifier,
    )
}

/**
 * Constructs [ShellCoachCallbacks] wiring [SettingsViewModel], [CoachViewModel], and [StrengthViewModel].
 *
 * @param viewModel Active [SettingsViewModel] handling AI Coach model, key, and profile saves.
 * @param coachUiState Collected [CoachUiState] snapshot.
 * @param strengthViewState Collected [StrengthHubViewState] snapshot.
 * @param coachViewModel Optional [CoachViewModel] handling prompt dispatch.
 * @param strengthViewModel Optional [StrengthViewModel] handling set/template actions.
 * @param onShareText External `ACTION_SEND` callback.
 */
private fun buildShellCoachCallbacks(
    viewModel: SettingsViewModel,
    coachUiState: CoachUiState,
    strengthViewState: StrengthHubViewState,
    coachViewModel: CoachViewModel?,
    strengthViewModel: StrengthViewModel?,
    onShareText: (String) -> Unit,
    onSignInWithGoogle: () -> Unit,
): ShellCoachCallbacks = ShellCoachCallbacks(
    coachUiState = coachUiState,
    onAskCoach = { context, prompt -> coachViewModel?.askCoach(context, prompt) },
    onClearCoachThread = { context -> coachViewModel?.clearThread(context) },
    onRetryCoachPrompt = { context -> coachViewModel?.retryLastPrompt(context) },
    onDismissCoachError = { context -> coachViewModel?.dismissError(context) },
    onShareText = onShareText,
    onSelectCoachModel = viewModel::selectCoachModel,
    onSaveGeminiApiKey = viewModel::saveGeminiApiKey,
    onClearGeminiApiKey = viewModel::clearGeminiApiKey,
    onSaveAthleteProfile = viewModel::saveAthleteProfile,
    onSetTimerFiveSecondAudioCueEnabled = viewModel::setTimerFiveSecondAudioCueEnabled,
    strengthViewState = strengthViewState,
    strengthCallbacks = buildStrengthLoggerCallbacks(strengthViewModel),
    onAcceptProposedRunFocus = { cue -> coachViewModel?.acceptProposedRunFocus(cue) },
    onAcceptProposedStrengthSwap = { swap -> coachViewModel?.acceptProposedStrengthSwap(swap) },
    onSaveBodyNote = { note -> coachViewModel?.saveBodyNote(note) },
    onDismissRunCue = { sessionId -> coachViewModel?.dismissRunCue(sessionId) },
    onUndoDismissRunCue = { sessionId -> coachViewModel?.undoDismissRunCue(sessionId) },
    onReopenCompletedWorkout = { sessionId -> strengthViewModel?.reopenCompletedWorkout(sessionId) },
    onSelectGymExperienceMode = viewModel::selectGymExperienceMode,
    onSaveGitHubFeedbackToken = viewModel::saveGitHubFeedbackToken,
    onClearGitHubFeedbackToken = viewModel::clearGitHubFeedbackToken,
    onSignInWithGoogle = onSignInWithGoogle,
    onSyncCloudNow = viewModel::syncCloudNow,
    onSignOutFromCloud = viewModel::signOutFromCloud,
)

/**
 * Maps optional [StrengthViewModel] methods into a [StrengthLoggerCallbacks] bundle.
 *
 * @param vm Optional [StrengthViewModel] instance.
 */
private fun buildStrengthLoggerCallbacks(vm: StrengthViewModel?): StrengthLoggerCallbacks {
    if (vm == null) return StrengthLoggerCallbacks()
    return StrengthLoggerCallbacks(
        onStartTemplate = vm::startWorkout,
        onAdjustWeight = vm::adjustWeight,
        onAdjustRepsOrSeconds = vm::adjustRepsOrSeconds,
        onSetExactWeight = vm::setExactWeight,
        onSetExactRepsOrSeconds = vm::setExactRepsOrSeconds,
        onSelectRir = vm::selectRir,
        onSelectRirWithDraft = vm::selectRir,
        onCycleSetType = vm::cycleSetType,
        onToggleSetCompleted = vm::toggleSetCompleted,
        onToggleSetCompletedWithDraft = vm::toggleSetCompleted,
        onAddSet = vm::addSet,
        onAddSetWithDraft = vm::addSet,
        onRemoveSet = vm::removeSet,
        onMoveExercise = vm::moveExercise,
        onSwapExercise = vm::swapExercise,
        onCreateAndSwapCustomExercise = vm::createAndSwapCustomExercise,
        onAddExercise = vm::addExercise,
        onCreateAndAddCustomExercise = vm::createAndAddCustomExercise,
        onUpdateNotes = vm::updateNotes,
        onStartQuickTimer = vm::startQuickTimer,
        onAddTimerSeconds = vm::addTimerSeconds,
        onSkipTimer = vm::skipTimer,
        onStartGuidedCircuit = vm::startGuidedCircuit,
        onTogglePauseGuidedCircuit = vm::togglePauseGuidedCircuit,
        onAddGuidedCircuitSeconds = vm::addGuidedCircuitSeconds,
        onSkipGuidedCircuitPhase = vm::skipGuidedCircuitPhase,
        onStopGuidedCircuit = vm::stopGuidedCircuit,
        onRequestFinish = vm::requestFinishWorkout,
        onConfirmFinishKeepTemplate = { vm.completeWorkout(updateMasterTemplate = false) },
        onConfirmFinishUpdateTemplate = { vm.completeWorkout(updateMasterTemplate = true) },
        onDismissFinishPrompt = vm::dismissFinishPrompt,
        onDiscardSession = vm::discardActiveWorkout,
        onSelectCompletedSessionForCoach = vm::selectCompletedSessionForCoach,
        onStartSafeDefaultTemplate = vm::startSafeDefaultWorkout,
        onStartRawTemplate = vm::startRawLastLoadsWorkout,
        onOpenTailorSheet = vm::openTailorSheet,
        onCloseTailorSheet = vm::closeTailorSheet,
        onSelectTailorLegs = vm::selectTailorLegsReadiness,
        onSelectTailorTime = vm::selectTailorTimeBudget,
        onNudgeTailorWeight = vm::nudgeTailorSlotWeight,
        onConfirmTailoredWorkout = vm::confirmTailoredWorkout,
        studioCallbacks = buildTemplateStudioCallbacks(vm),
    )
}

/**
 * Maps [StrengthViewModel] Program & Template Studio methods into a [TemplateStudioCallbacks] bundle.
 *
 * @param vm Active [StrengthViewModel] handling template draft edits, library additions, and archives.
 */
private fun buildTemplateStudioCallbacks(vm: StrengthViewModel): TemplateStudioCallbacks = TemplateStudioCallbacks(
    onOpenNewTemplate = vm::openNewTemplateStudio,
    onOpenEditTemplate = vm::openEditTemplateStudio,
    onCloseStudio = vm::closeTemplateStudio,
    onUpdateTitle = vm::updateStudioTitle,
    onUpdateFocusBadge = vm::updateStudioFocusBadge,
    onToggleTimedCircuit = vm::toggleStudioTimedCircuit,
    onAdjustRestSeconds = vm::adjustStudioRestSeconds,
    onAdjustWorkSeconds = vm::adjustStudioWorkSeconds,
    onAdjustTransitionSeconds = vm::adjustStudioTransitionSeconds,
    onAdjustRoundsCount = vm::adjustStudioRoundsCount,
    onAddSlot = vm::addExerciseToStudioDraft,
    onRemoveSlot = vm::removeStudioSlot,
    onMoveSlot = vm::moveStudioSlot,
    onAdjustSlotSets = vm::adjustStudioSlotSets,
    onAdjustSlotRepsOrSeconds = vm::adjustStudioSlotRepsOrSeconds,
    onAdjustSlotWeight = vm::adjustStudioSlotWeight,
    onToggleSlotWarmup = vm::toggleStudioSlotWarmup,
    onToggleSlotTopSet = vm::toggleStudioSlotTopSet,
    onSaveTemplate = vm::saveStudioTemplate,
    onDuplicateTemplate = vm::duplicateTemplate,
    onMoveTemplate = vm::moveTemplate,
    onArchiveTemplate = vm::archiveTemplate,
    onRestoreTemplate = vm::restoreTemplate,
    onCreateCustomExercise = { name, pattern, isTimed -> vm.createCustomExercise(name, pattern, isTimed) },
)

/**
 * Collects [StrengthViewModel.uiState] with lifecycle awareness when [strengthViewModel] is provided,
 * or returns an empty [StrengthHubViewState] default when omitted.
 *
 * @param strengthViewModel Optional [StrengthViewModel] instance.
 * @return Active [StrengthHubViewState] snapshot.
 */
@Composable
private fun observeStrengthUiState(strengthViewModel: StrengthViewModel?): StrengthHubViewState {
    if (strengthViewModel == null) {
        return StrengthHubViewState()
    }
    val collectedState by strengthViewModel.uiState.collectAsStateWithLifecycle()
    return collectedState
}

/**
 * Collects [CoachViewModel.uiState] with lifecycle awareness when [coachViewModel] is provided,
 * or returns an empty [CoachUiState] default when omitted.
 *
 * @param coachViewModel Optional [CoachViewModel] instance.
 * @return Active [CoachUiState] snapshot.
 */
@Composable
private fun observeCoachUiState(coachViewModel: CoachViewModel?): CoachUiState {
    if (coachViewModel == null) {
        return CoachUiState()
    }
    val collectedState by coachViewModel.uiState.collectAsStateWithLifecycle()
    return collectedState
}

/**
 * Collects [RunsViewModel.uiState] with lifecycle awareness when [runsViewModel] is provided,
 * or returns an empty [RunsUiState] default when omitted.
 *
 * @param runsViewModel Optional [RunsViewModel] instance.
 * @return Active [RunsUiState] snapshot.
 */
@Composable
private fun observeRunsUiState(runsViewModel: RunsViewModel?): RunsUiState {
    if (runsViewModel == null) {
        return RunsUiState()
    }
    val collectedState by runsViewModel.uiState.collectAsStateWithLifecycle()
    return collectedState
}

/**
 * Stateless Material 3 4-tab application shell hosting the top [HealthConnectBanner],
 * bottom [NavigationBar], and [NavHost] destinations (`Today`, `Runs`, `Strength`, `Settings`,
 * plus the full-screen `RunDetailScreen` route).
 *
 * @param uiState Snapshot of [SettingsUiState] rendered across tabs and banner.
 * @param onAdjustFloorBpm Callback invoked to adjust Zone 2 floor BPM.
 * @param onAdjustCeilingBpm Callback invoked to adjust Zone 2 ceiling BPM.
 * @param onResetZoneToDefault Callback invoked to reset Zone 2 bounds to default.
 * @param onSelectRunningStage Callback invoked when switching [RunningStage].
 * @param onAdjustWeeklyGoal Callback invoked to adjust weekly workout session target.
 * @param onHealthConnectAction Callback invoked from Health Connect banner or settings actions.
 * @param runsUiState Snapshot of [RunsUiState] supplying analyzed runs and progression summaries.
 * @param onLaunchNrc Callback invoked when launching Nike Run Club from Today or Runs.
 * @param onSyncRuns Callback invoked when manually syncing Health Connect runs.
 * @param onSaveRunAnnotation Callback invoked with `(sessionId, runTag, notes)` from Run Detail.
 * @param coachCallbacks Optional [ShellCoachCallbacks] wiring Cloud Gemini AI Coach state and actions.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds for readiness and elapsed timers.
 * @param diagnosticLogBuffer Optional bounded [DiagnosticLogBuffer] recording sanitized navigation/app events.
 * @param onSubmitFeedback Suspending callback submitting a [FeedbackDraft] to GitHub Issues.
 * @param onShareFeedbackBundle Fallback callback launching Android Share Sheet with diagnostics + optional PNG.
 * @param modifier Optional [Modifier] applied to the [Scaffold].
 * @param navController [NavHostController] managing tab and detail navigation state.
 */
@Composable
fun FitAppShell(
    uiState: SettingsUiState,
    onAdjustFloorBpm: (Int) -> Unit = {},
    onAdjustCeilingBpm: (Int) -> Unit = {},
    onResetZoneToDefault: () -> Unit = {},
    onSelectRunningStage: (RunningStage) -> Unit = {},
    onAdjustWeeklyGoal: (Int) -> Unit = {},
    onHealthConnectAction: () -> Unit = {},
    runsUiState: RunsUiState = RunsUiState(),
    onLaunchNrc: () -> Unit = {},
    onSyncRuns: () -> Unit = {},
    onSaveRunAnnotation: (String, RunTag, String) -> Unit = { _, _, _ -> },
    coachCallbacks: ShellCoachCallbacks = ShellCoachCallbacks(),
    clockMillis: () -> Long = System::currentTimeMillis,
    diagnosticLogBuffer: DiagnosticLogBuffer? = null,
    onSubmitFeedback: suspend (FeedbackDraft) -> FeedbackSubmitResult = {
        FeedbackSubmitResult.FallbackRequired("Configure a GitHub token in Settings or tap Share Diagnostic Bundle.")
    },
    onShareFeedbackBundle: (String, ByteArray?) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: TopLevelTab.TODAY.route
    val isFullScreenRoute = currentRoute == AppRoutes.RUN_DETAIL_PATTERN ||
        currentRoute == AppRoutes.TEMPLATE_STUDIO ||
        currentRoute == AppRoutes.ACTIVE_WORKOUT
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val hostView = LocalView.current
    val resolvedDiagnosticBuffer = remember(diagnosticLogBuffer) {
        diagnosticLogBuffer ?: DiagnosticLogBuffer()
    }
    var isFeedbackSheetOpen by rememberSaveable { mutableStateOf(false) }
    var feedbackContextSnapshot by remember { mutableStateOf<FeedbackAppContext?>(null) }
    var feedbackScreenshotPng by remember { mutableStateOf<ByteArray?>(null) }

    LaunchedEffect(currentRoute) {
        resolvedDiagnosticBuffer.record(tag = "nav", message = "Route -> $currentRoute")
    }

    val openFeedbackSheet: () -> Unit = {
        coroutineScope.launch {
            val capturedPng = WindowScreenshotCapturer.capturePngBytes(hostView)
            feedbackScreenshotPng = capturedPng
            feedbackContextSnapshot = buildFeedbackAppContext(
                activeRoute = currentRoute,
                uiState = uiState,
                strengthViewState = coachCallbacks.strengthViewState,
                diagnosticLogBuffer = resolvedDiagnosticBuffer,
            )
            isFeedbackSheetOpen = true
        }
    }

    val shellCoachCallbacks = coachCallbacks.copy(
        onOpenFeedback = openFeedbackSheet,
        onDismissRunCue = { sessionId ->
            coachCallbacks.onDismissRunCue(sessionId)
            coroutineScope.launch {
                val result = snackbarHostState.showSnackbar(
                    message = "Pre-run cue dismissed",
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    coachCallbacks.onUndoDismissRunCue(sessionId)
                }
            }
        },
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            if (!isFullScreenRoute) {
                FitBottomNavigationBar(
                    currentRoute = currentRoute,
                    onSelectTab = { tab -> navigateToTopLevelTab(navController, tab) },
                    onOpenFeedback = openFeedbackSheet,
                )
            }
        },
    ) { innerPadding ->
        FitShellBody(
            innerPadding = innerPadding,
            isFullScreenRoute = isFullScreenRoute,
            navController = navController,
            uiState = uiState,
            runsUiState = runsUiState,
            onAdjustFloorBpm = onAdjustFloorBpm,
            onAdjustCeilingBpm = onAdjustCeilingBpm,
            onResetZoneToDefault = onResetZoneToDefault,
            onSelectRunningStage = onSelectRunningStage,
            onAdjustWeeklyGoal = onAdjustWeeklyGoal,
            onHealthConnectAction = onHealthConnectAction,
            onLaunchNrc = onLaunchNrc,
            onSyncRuns = onSyncRuns,
            onSaveRunAnnotation = onSaveRunAnnotation,
            coachCallbacks = shellCoachCallbacks,
            clockMillis = clockMillis,
            onWorkoutFinishedSnackbar = { finishedId ->
                coroutineScope.launch {
                    val result = snackbarHostState.showSnackbar(
                        message = "Workout finished",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        coachCallbacks.onReopenCompletedWorkout(finishedId)
                    }
                }
            },
            onDismissWorkoutSnackbar = { snackbarHostState.currentSnackbarData?.dismiss() },
            showGlobalHubFeedbackTrigger = false,
            onOpenFeedback = openFeedbackSheet,
        )
    }

    if (isFeedbackSheetOpen) {
        val activeContext = feedbackContextSnapshot ?: buildFeedbackAppContext(
            activeRoute = currentRoute,
            uiState = uiState,
            strengthViewState = coachCallbacks.strengthViewState,
            diagnosticLogBuffer = resolvedDiagnosticBuffer,
        )
        FeedbackSheet(
            appContext = activeContext,
            tokenVaultStatus = uiState.gitHubTokenVaultStatus,
            preCapturedScreenshotPng = feedbackScreenshotPng,
            onSubmitToGitHub = onSubmitFeedback,
            onShareFallback = onShareFeedbackBundle,
            onDismiss = {
                isFeedbackSheetOpen = false
                feedbackScreenshotPng = null
            },
        )
    }
}

/**
 * Builds a sanitized non-PII [FeedbackAppContext] snapshot for the currently visible destination.
 *
 * @param activeRoute Active Compose Navigation route string.
 * @param uiState Current [SettingsUiState] supplying Health Connect readiness.
 * @param strengthViewState Current [StrengthHubViewState] supplying optional active workout summary.
 * @param diagnosticLogBuffer Bounded in-memory [DiagnosticLogBuffer].
 */
private fun buildFeedbackAppContext(
    activeRoute: String,
    uiState: SettingsUiState,
    strengthViewState: StrengthHubViewState,
    diagnosticLogBuffer: DiagnosticLogBuffer,
): FeedbackAppContext {
    val hc = uiState.healthPermissions
    val hcSummary = "${hc.availability.name} (${hc.grantedPermissions.size}/${hc.requiredPermissions.size} required granted)"
    val activeWorkoutSummary = strengthViewState.activeSession?.let { session ->
        val (completedSets, totalSets) = countSessionSetCompletion(session)
        val timerSummary = if (strengthViewState.restTimer.isRunning) {
            "rest ${strengthViewState.restTimer.remainingSeconds}s"
        } else {
            "no timer"
        }
        "${session.title} ($completedSets/$totalSets sets, $timerSummary)"
    }
    return FeedbackAppContext(
        appVersionName = BuildConfig.VERSION_NAME,
        appVersionCode = BuildConfig.VERSION_CODE,
        androidApiLevel = Build.VERSION.SDK_INT,
        deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        activeRoute = activeRoute,
        healthConnectSummary = hcSummary,
        activeWorkoutSummary = activeWorkoutSummary,
        recentEvents = diagnosticLogBuffer.snapshot(),
    )
}

/**
 * Inner content column inside [FitAppShell] stacking the optional [HealthConnectBanner] above [FitNavHost].
 *
 * @param innerPadding Inset [PaddingValues] supplied by the outer [Scaffold].
 * @param isFullScreenRoute Whether a full-screen detail or studio route is currently active.
 * @param navController Active [NavHostController] managing routes.
 * @param uiState Snapshot of [SettingsUiState] rendered across tabs and banner.
 * @param runsUiState Snapshot of [RunsUiState] supplying analyzed runs and progression summaries.
 * @param onAdjustFloorBpm Callback invoked to adjust Zone 2 floor BPM.
 * @param onAdjustCeilingBpm Callback invoked to adjust Zone 2 ceiling BPM.
 * @param onResetZoneToDefault Callback invoked to reset Zone 2 bounds to default.
 * @param onSelectRunningStage Callback invoked when switching [RunningStage].
 * @param onAdjustWeeklyGoal Callback invoked to adjust weekly workout session target.
 * @param onHealthConnectAction Callback invoked from Health Connect banner or settings actions.
 * @param onLaunchNrc Callback invoked when launching Nike Run Club.
 * @param onSyncRuns Callback invoked when manually syncing Health Connect runs.
 * @param onSaveRunAnnotation Callback invoked with `(sessionId, runTag, notes)` from Run Detail.
 * @param coachCallbacks [ShellCoachCallbacks] wiring Cloud Gemini AI Coach state and actions.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds.
 * @param onWorkoutFinishedSnackbar Callback displaying the post-finish `"Undo"` snackbar for `sessionId`.
 * @param onDismissWorkoutSnackbar Callback dismissing any visible workout snackbar when resuming.
 * @param showGlobalHubFeedbackTrigger Whether to render the subtle top-end feedback trigger on hub tabs.
 * @param onOpenFeedback Callback opening the global in-app Feedback & Bug Reporter sheet.
 */
@Composable
private fun FitShellBody(
    innerPadding: PaddingValues,
    isFullScreenRoute: Boolean,
    navController: NavHostController,
    uiState: SettingsUiState,
    runsUiState: RunsUiState,
    onAdjustFloorBpm: (Int) -> Unit,
    onAdjustCeilingBpm: (Int) -> Unit,
    onResetZoneToDefault: () -> Unit,
    onSelectRunningStage: (RunningStage) -> Unit,
    onAdjustWeeklyGoal: (Int) -> Unit,
    onHealthConnectAction: () -> Unit,
    onLaunchNrc: () -> Unit,
    onSyncRuns: () -> Unit,
    onSaveRunAnnotation: (String, RunTag, String) -> Unit,
    coachCallbacks: ShellCoachCallbacks,
    clockMillis: () -> Long,
    onWorkoutFinishedSnackbar: (String) -> Unit,
    onDismissWorkoutSnackbar: () -> Unit,
    showGlobalHubFeedbackTrigger: Boolean,
    onOpenFeedback: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!isFullScreenRoute && !uiState.healthPermissions.allPermissionsGranted) {
                HealthConnectBanner(
                    healthPermissions = uiState.healthPermissions,
                    onActionClick = onHealthConnectAction,
                )
            }
            FitNavHost(
                navController = navController,
                uiState = uiState,
                runsUiState = runsUiState,
                onAdjustFloorBpm = onAdjustFloorBpm,
                onAdjustCeilingBpm = onAdjustCeilingBpm,
                onResetZoneToDefault = onResetZoneToDefault,
                onSelectRunningStage = onSelectRunningStage,
                onAdjustWeeklyGoal = onAdjustWeeklyGoal,
                onHealthConnectAction = onHealthConnectAction,
                onLaunchNrc = onLaunchNrc,
                onSyncRuns = onSyncRuns,
                onSaveRunAnnotation = onSaveRunAnnotation,
                coachCallbacks = coachCallbacks,
                clockMillis = clockMillis,
                onWorkoutFinishedSnackbar = onWorkoutFinishedSnackbar,
                onDismissWorkoutSnackbar = onDismissWorkoutSnackbar,
                modifier = Modifier.weight(CONTENT_FILL_WEIGHT),
            )
        }
        if (!isFullScreenRoute && showGlobalHubFeedbackTrigger) {
            IconButton(
                onClick = onOpenFeedback,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = BannerVerticalMargin, end = BannerVerticalMargin)
                    .defaultMinSize(minWidth = DialogButtonMinHeight, minHeight = DialogButtonMinHeight)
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
}

/**
 * Persistent Material 3 bottom navigation bar rendering all four [TopLevelTab] entries plus a
 * compact trailing `48dp` feedback trigger accessible from every top-level hub tab.
 *
 * @param currentRoute Currently active Navigation Compose destination route.
 * @param onSelectTab Callback invoked when the user taps a bottom navigation item.
 * @param onOpenFeedback Callback opening the global in-app Feedback & Bug Reporter sheet.
 */
@Composable
private fun FitBottomNavigationBar(
    currentRoute: String,
    onSelectTab: (TopLevelTab) -> Unit,
    onOpenFeedback: () -> Unit,
) {
    val semantics = FitThemeTokens.semanticColors
    val navItemColors = NavigationBarItemDefaults.colors(
        indicatorColor = semantics.coachContainer,
        selectedIconColor = semantics.coachAccent,
        selectedTextColor = semantics.coachAccent,
    )
    NavigationBar {
        TopLevelTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = currentRoute == tab.route,
                onClick = { onSelectTab(tab) },
                icon = { TopLevelTabIcon(tab = tab) },
                label = { Text(text = tab.label, maxLines = 1) },
                colors = navItemColors,
                modifier = Modifier.testTag("nav_${tab.route}"),
            )
        }
        IconButton(
            onClick = onOpenFeedback,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .padding(end = BannerVerticalMargin)
                .defaultMinSize(minWidth = DialogButtonMinHeight, minHeight = DialogButtonMinHeight)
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
 * Renders the bespoke vector drawable or Material icon associated with [tab].
 *
 * @param tab Target [TopLevelTab] destination.
 */
@Composable
private fun TopLevelTabIcon(tab: TopLevelTab) {
    when (tab) {
        TopLevelTab.TODAY -> Icon(imageVector = Icons.Default.Home, contentDescription = tab.label)
        TopLevelTab.RUNS -> Icon(painter = painterResource(R.drawable.ic_run_24), contentDescription = tab.label)
        TopLevelTab.STRENGTH -> Icon(painter = painterResource(R.drawable.ic_dumbbell_24), contentDescription = tab.label)
        TopLevelTab.SETTINGS -> Icon(imageVector = Icons.Default.Settings, contentDescription = tab.label)
    }
}

/**
 * Compact top banner displayed whenever required Health Connect permissions are incomplete.
 *
 * @param healthPermissions Current [HealthPermissionState] driving message and CTA label.
 * @param onActionClick Callback invoked when `"hc_banner_action"` is pressed.
 * @param modifier Optional [Modifier] applied to the banner surface.
 */
@Composable
fun HealthConnectBanner(
    healthPermissions: HealthPermissionState,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(BannerCornerRadius),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = BannerHorizontalMargin, vertical = BannerVerticalMargin)
            .testTag("hc_banner"),
    ) {
        HealthConnectBannerContentRow(healthPermissions = healthPermissions, onActionClick = onActionClick)
    }
}

/**
 * Inner icon, message, and CTA button row rendered inside [HealthConnectBanner].
 *
 * @param healthPermissions Current [HealthPermissionState] driving prompt and button labels.
 * @param onActionClick Callback invoked when `"hc_banner_action"` is pressed.
 */
@Composable
private fun HealthConnectBannerContentRow(
    healthPermissions: HealthPermissionState,
    onActionClick: () -> Unit,
) {
    Row(
        modifier = Modifier.padding(BannerInnerPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BannerItemSpacing),
    ) {
        Icon(imageVector = Icons.Default.Warning, contentDescription = null)
        Text(
            text = resolveBannerMessage(healthPermissions),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(CONTENT_FILL_WEIGHT),
        )
        Button(
            onClick = onActionClick,
            contentPadding = PaddingValues(BannerButtonHorizontalPadding, BannerButtonVerticalPadding),
            modifier = Modifier.testTag("hc_banner_action"),
        ) {
            Text(text = resolveBannerActionLabel(healthPermissions), style = MaterialTheme.typography.labelMedium)
        }
    }
}

/**
 * Produces a concise status prompt for [HealthConnectBanner] that fits comfortably on `411dp`.
 *
 * @param healthPermissions Current [HealthPermissionState] snapshot.
 * @return Short banner prompt string.
 */
private fun resolveBannerMessage(healthPermissions: HealthPermissionState): String {
    return when (healthPermissions.availability) {
        HealthConnectAvailability.UPDATE_REQUIRED ->
            "Update Health Connect to sync Pixel Watch 3 runs."
        HealthConnectAvailability.NOT_SUPPORTED ->
            "Install Health Connect to enable run & strength sync."
        HealthConnectAvailability.AVAILABLE ->
            "Grant Health Connect access for Fitbit Zone 2 run sync."
    }
}

/**
 * Produces a short CTA label for the [HealthConnectBanner] action button.
 *
 * @param healthPermissions Current [HealthPermissionState] snapshot.
 * @return Short button label string.
 */
private fun resolveBannerActionLabel(healthPermissions: HealthPermissionState): String {
    return when (healthPermissions.availability) {
        HealthConnectAvailability.UPDATE_REQUIRED -> "Update"
        HealthConnectAvailability.NOT_SUPPORTED -> "Install"
        HealthConnectAvailability.AVAILABLE -> "Grant"
    }
}

/**
 * Navigation graph connecting [TodayScreen], [RunsScreen], [StrengthHubScreen], [SettingsScreen],
 * and the full-screen [RunDetailScreen] route.
 *
 * @param navController Active [NavHostController] managing routes.
 * @param uiState Current [SettingsUiState] shared across destinations.
 * @param runsUiState Current [RunsUiState] supplying run history and progression metrics.
 * @param onAdjustFloorBpm Callback invoked to adjust Zone 2 floor BPM.
 * @param onAdjustCeilingBpm Callback invoked to adjust Zone 2 ceiling BPM.
 * @param onResetZoneToDefault Callback invoked to reset Zone 2 bounds to default.
 * @param onSelectRunningStage Callback invoked to switch [RunningStage].
 * @param onAdjustWeeklyGoal Callback invoked to adjust weekly session goal.
 * @param onHealthConnectAction Callback invoked to request permissions or open Health Connect.
 * @param onLaunchNrc Callback invoked to launch Nike Run Club.
 * @param onSyncRuns Callback invoked to trigger Health Connect run sync.
 * @param onSaveRunAnnotation Callback invoked to persist a run tag and qualitative notes.
 * @param coachCallbacks [ShellCoachCallbacks] wiring Cloud Gemini AI Coach state and actions.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds.
 * @param onWorkoutFinishedSnackbar Callback displaying the post-finish `"Undo"` snackbar for `sessionId`.
 * @param onDismissWorkoutSnackbar Callback dismissing any visible workout snackbar when resuming.
 * @param modifier [Modifier] applied to the [NavHost].
 */
@Composable
private fun FitNavHost(
    navController: NavHostController,
    uiState: SettingsUiState,
    runsUiState: RunsUiState,
    onAdjustFloorBpm: (Int) -> Unit,
    onAdjustCeilingBpm: (Int) -> Unit,
    onResetZoneToDefault: () -> Unit,
    onSelectRunningStage: (RunningStage) -> Unit,
    onAdjustWeeklyGoal: (Int) -> Unit,
    onHealthConnectAction: () -> Unit,
    onLaunchNrc: () -> Unit,
    onSyncRuns: () -> Unit,
    onSaveRunAnnotation: (String, RunTag, String) -> Unit,
    coachCallbacks: ShellCoachCallbacks,
    clockMillis: () -> Long,
    onWorkoutFinishedSnackbar: (String) -> Unit,
    onDismissWorkoutSnackbar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeSessionId = coachCallbacks.strengthViewState.activeSession?.sessionId
    val completedSessionIds = coachCallbacks.strengthViewState.completedSessions.map { it.sessionId }
    var previousSessionId by rememberSaveable { mutableStateOf(activeSessionId) }
    var candidateFinishedId by rememberSaveable { mutableStateOf<String?>(null) }
    var lastNotifiedFinishedId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(activeSessionId, completedSessionIds) {
        val priorId = previousSessionId
        if (priorId == null && activeSessionId != null) {
            candidateFinishedId = null
            lastNotifiedFinishedId = null
            onDismissWorkoutSnackbar()
            navigateToActiveWorkout(navController)
        } else if (priorId != null && activeSessionId == null) {
            candidateFinishedId = priorId
        }
        previousSessionId = activeSessionId
        val finishedId = candidateFinishedId
        if (activeSessionId == null &&
            finishedId != null &&
            finishedId != lastNotifiedFinishedId &&
            finishedId in completedSessionIds
        ) {
            lastNotifiedFinishedId = finishedId
            candidateFinishedId = null
            onWorkoutFinishedSnackbar(finishedId)
        }
    }

    NavHost(navController = navController, startDestination = TopLevelTab.TODAY.route, modifier = modifier) {
        composable(TopLevelTab.TODAY.route) {
            TodayDestination(navController, uiState.settings, runsUiState, coachCallbacks, onLaunchNrc, onSyncRuns, clockMillis)
        }
        composable(TopLevelTab.RUNS.route) {
            RunsDestination(navController, uiState, runsUiState, coachCallbacks, onSelectRunningStage, onHealthConnectAction, onLaunchNrc, onSyncRuns, clockMillis)
        }
        composable(TopLevelTab.STRENGTH.route) {
            StrengthDestination(navController, uiState.settings, coachCallbacks)
        }
        composable(TopLevelTab.SETTINGS.route) {
            SettingsDestination(uiState, onAdjustFloorBpm, onAdjustCeilingBpm, onResetZoneToDefault, onSelectRunningStage, onAdjustWeeklyGoal, onHealthConnectAction, coachCallbacks)
        }
        composable(AppRoutes.RUN_DETAIL_PATTERN) { backStackEntry ->
            RunDetailDestination(
                backStackEntry = backStackEntry,
                navController = navController,
                settings = uiState.settings,
                runsUiState = runsUiState,
                onBackClick = {
                    if (navController.currentBackStackEntry?.destination?.route == AppRoutes.RUN_DETAIL_PATTERN) {
                        navController.popBackStack()
                    }
                },
                onSaveRunAnnotation = onSaveRunAnnotation,
                coachCallbacks = coachCallbacks,
            )
        }
        composable(AppRoutes.TEMPLATE_STUDIO) {
            TemplateStudioDestination(navController = navController, coachCallbacks = coachCallbacks)
        }
        composable(AppRoutes.ACTIVE_WORKOUT) {
            ActiveWorkoutDestination(
                navController = navController,
                gymExperienceMode = uiState.settings.gymExperienceMode,
                coachCallbacks = coachCallbacks,
                clockMillis = clockMillis,
            )
        }
    }
}

/**
 * Hosts [StrengthHubScreen] paired with the unified Cloud Gemini Strength Coach card.
 *
 * @param navController Active [NavHostController] for navigating to Settings if key setup is needed.
 * @param settings Active [UserSettings] supplying model and athlete profile context.
 * @param coachCallbacks [ShellCoachCallbacks] providing coach state and prompt actions.
 */
@Composable
private fun StrengthDestination(
    navController: NavHostController,
    settings: UserSettings,
    coachCallbacks: ShellCoachCallbacks,
) {
    val strengthState = coachCallbacks.strengthViewState
    val strengthContext = resolveActiveStrengthCoachContext(strengthState, settings.athleteProfileSummary)
    val coachState = coachCallbacks.coachUiState
    val baseCallbacks = coachCallbacks.strengthCallbacks
    val baseStudioCallbacks = baseCallbacks.studioCallbacks
    val navigateIfActive: () -> Unit = {
        if (strengthState.activeSession != null) {
            navigateToActiveWorkout(navController)
        }
    }
    val navAwareCallbacks = baseCallbacks.copy(
        onStartTemplate = { templateId ->
            baseCallbacks.onStartTemplate(templateId)
            navigateIfActive()
        },
        onStartSafeDefaultTemplate = { templateId ->
            baseCallbacks.onStartSafeDefaultTemplate(templateId)
            navigateIfActive()
        },
        onStartRawTemplate = { templateId ->
            baseCallbacks.onStartRawTemplate(templateId)
            navigateIfActive()
        },
        onConfirmTailoredWorkout = {
            baseCallbacks.onConfirmTailoredWorkout()
            navigateIfActive()
        },
        studioCallbacks = baseStudioCallbacks.copy(
            onOpenNewTemplate = {
                baseStudioCallbacks.onOpenNewTemplate()
                navigateToTemplateStudio(navController)
            },
            onOpenEditTemplate = { templateId ->
                baseStudioCallbacks.onOpenEditTemplate(templateId)
                navigateToTemplateStudio(navController)
            },
        ),
    )
    val strengthCoachNotes = remember(strengthState.completedSessions, coachState.threadsByWorkoutKey) {
        strengthState.completedSessions.mapNotNull { summary ->
            coachState.strengthCoachSnippetFor(summary.sessionId)?.let { snippet ->
                summary.sessionId to snippet
            }
        }.toMap()
    }
    StrengthHubScreen(
        viewState = strengthState,
        callbacks = navAwareCallbacks,
        onResumeActiveWorkout = { navigateToActiveWorkout(navController) },
        onReopenCompletedWorkout = coachCallbacks.onReopenCompletedWorkout,
        coachNotesBySessionId = strengthCoachNotes,
        coachContent = {
            WorkoutCoachCard(
                context = strengthContext,
                messages = coachState.messagesFor(strengthContext),
                isLoading = coachState.isLoading(strengthContext),
                errorMessage = coachState.errorFor(strengthContext),
                apiKeyStatus = coachState.apiKeyStatus,
                activeModel = settings.coachModel,
                onAskCoach = { prompt -> coachCallbacks.onAskCoach(strengthContext, prompt) },
                onShareToGeminiApp = coachCallbacks.onShareText,
                onOpenSettings = { navigateToTopLevelTab(navController, TopLevelTab.SETTINGS) },
                onClearThread = { coachCallbacks.onClearCoachThread(strengthContext) },
                onRetryLastPrompt = { coachCallbacks.onRetryCoachPrompt(strengthContext) },
                onDismissError = { coachCallbacks.onDismissCoachError(strengthContext) },
                onAcceptProposedRunFocus = coachCallbacks.onAcceptProposedRunFocus,
                onAcceptProposedStrengthSwap = coachCallbacks.onAcceptProposedStrengthSwap,
                onSaveBodyNote = coachCallbacks.onSaveBodyNote,
                activeRunFocusCue = coachState.activeRunFocusCue,
                strengthFocusByTemplateId = coachState.strengthFocusByTemplateId,
                acceptedSwapsByTemplateId = coachState.acceptedSwapsByTemplateId,
                activeBodyNote = coachState.activeBodyNote,
                isRunCueDismissed = coachState.isRunCueDismissed,
            )
        },
    )
}

/**
 * Selects the focused completed strength session's [StrengthCoachContext] when available, or
 * falls back to [buildDefaultStrengthHubCoachContext] before the first lift is logged.
 *
 * @param strengthState Current [StrengthHubViewState] containing completed sessions and selection.
 * @param athleteProfileSummary Persisted athlete goal summary from Settings.
 */
private fun resolveActiveStrengthCoachContext(
    strengthState: StrengthHubViewState,
    athleteProfileSummary: String,
): StrengthCoachContext {
    val focused = strengthState.completedSessions.firstOrNull { summary ->
        summary.sessionId == strengthState.selectedCoachSessionId
    } ?: strengthState.completedSessions.firstOrNull()
    return focused?.coachContext?.copy(athleteProfileSummary = athleteProfileSummary)
        ?: buildDefaultStrengthHubCoachContext(athleteProfileSummary)
}

/**
 * Builds the Strength Hub's 4-routine RIR coaching context so athletes can ask Strength + Hybrid
 * programming questions immediately alongside Run split analysis.
 *
 * @param athleteProfileSummary Persisted athlete goal and background summary.
 */
private fun buildDefaultStrengthHubCoachContext(
    athleteProfileSummary: String,
): StrengthCoachContext = StrengthCoachContext(
    sessionId = "hub-personal-program",
    templateTitle = "4-Template Personal Strength Program",
    durationSeconds = TEMPLATE_COACH_DURATION_SECONDS,
    exercises = listOf(
        StrengthExerciseCoachSummary(
            exerciseName = "Heavy Bench / Squat / Deadlift + Home Timed Circuit",
            movementPattern = "Full Hybrid Split",
            sets = listOf(
                StrengthSetCoachSummary(
                    setNumber = TEMPLATE_COACH_FIRST_SET_NUMBER,
                    setTypeLabel = "Top + Working",
                    weightLbs = TEMPLATE_COACH_PLACEHOLDER_WEIGHT_LBS,
                    repsOrSeconds = TEMPLATE_COACH_TARGET_REPS,
                    rir = TEMPLATE_COACH_TARGET_RIR,
                ),
            ),
        ),
    ),
    hoursUntilNextRunHint = "Balancing lifting recovery with Zone 2 continuous run progression.",
    athleteProfileSummary = athleteProfileSummary,
)

/**
 * Hosts [SettingsScreen] inside [FitNavHost] and forwards all preference, Health Connect, and AI Coach callbacks.
 *
 * @param uiState Current [SettingsUiState] snapshot.
 * @param onAdjustFloorBpm Callback invoked to adjust Zone 2 floor BPM.
 * @param onAdjustCeilingBpm Callback invoked to adjust Zone 2 ceiling BPM.
 * @param onResetZoneToDefault Callback invoked to reset Zone 2 bounds to default.
 * @param onSelectRunningStage Callback invoked to switch [RunningStage].
 * @param onAdjustWeeklyGoal Callback invoked to adjust weekly session goal.
 * @param onHealthConnectAction Callback invoked to request permissions or open Health Connect.
 * @param coachCallbacks [ShellCoachCallbacks] wiring AI Coach key and model actions.
 */
@Composable
private fun SettingsDestination(
    uiState: SettingsUiState,
    onAdjustFloorBpm: (Int) -> Unit,
    onAdjustCeilingBpm: (Int) -> Unit,
    onResetZoneToDefault: () -> Unit,
    onSelectRunningStage: (RunningStage) -> Unit,
    onAdjustWeeklyGoal: (Int) -> Unit,
    onHealthConnectAction: () -> Unit,
    coachCallbacks: ShellCoachCallbacks,
) {
    SettingsScreen(
        uiState = uiState,
        onAdjustFloorBpm = onAdjustFloorBpm,
        onAdjustCeilingBpm = onAdjustCeilingBpm,
        onResetZoneToDefault = onResetZoneToDefault,
        onSelectRunningStage = onSelectRunningStage,
        onAdjustWeeklyGoal = onAdjustWeeklyGoal,
        onHealthConnectAction = onHealthConnectAction,
        onSelectCoachModel = coachCallbacks.onSelectCoachModel,
        onSaveGeminiApiKey = coachCallbacks.onSaveGeminiApiKey,
        onClearGeminiApiKey = coachCallbacks.onClearGeminiApiKey,
        onSaveAthleteProfile = coachCallbacks.onSaveAthleteProfile,
        onSetTimerFiveSecondAudioCueEnabled = coachCallbacks.onSetTimerFiveSecondAudioCueEnabled,
        onSelectGymExperienceMode = coachCallbacks.onSelectGymExperienceMode,
        onSaveGitHubFeedbackToken = coachCallbacks.onSaveGitHubFeedbackToken,
        onClearGitHubFeedbackToken = coachCallbacks.onClearGitHubFeedbackToken,
        onOpenFeedback = { coachCallbacks.onOpenFeedback?.invoke() },
        onSignInWithGoogle = coachCallbacks.onSignInWithGoogle,
        onSyncCloudNow = coachCallbacks.onSyncCloudNow,
        onSignOutFromCloud = coachCallbacks.onSignOutFromCloud,
    )
}

/**
 * Hosts the full-screen [ActiveStrengthScreen] inside [FitNavHost] and pops cleanly back to
 * [TopLevelTab.STRENGTH] whenever `activeSession` becomes `null` (completed or discarded).
 *
 * @param navController Active [NavHostController] managing active workout entry and exit pops.
 * @param gymExperienceMode Active [GymExperienceMode] governing exercise swap breadth.
 * @param coachCallbacks [ShellCoachCallbacks] supplying `strengthViewState` and logger callbacks.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds for elapsed timer.
 */
@Composable
private fun ActiveWorkoutDestination(
    navController: NavHostController,
    gymExperienceMode: GymExperienceMode,
    coachCallbacks: ShellCoachCallbacks,
    clockMillis: () -> Long,
) {
    val strengthState = coachCallbacks.strengthViewState
    val activeSession = strengthState.activeSession
    if (activeSession == null) {
        LaunchedEffect(Unit) {
            popFromActiveWorkout(navController)
        }
        return
    }
    var showIncompleteFinishDialog by rememberSaveable(activeSession.sessionId) { mutableStateOf(false) }
    val (completedSets, totalSets) = countSessionSetCompletion(activeSession)
    val wrappedCallbacks = coachCallbacks.strengthCallbacks.copy(
        onRequestFinish = {
            if (completedSets < totalSets && !activeSession.hasStructuralChanges) {
                showIncompleteFinishDialog = true
            } else {
                coachCallbacks.strengthCallbacks.onRequestFinish()
            }
        },
    )
    ActiveStrengthScreen(
        session = activeSession,
        viewState = strengthState,
        callbacks = wrappedCallbacks,
        onBack = { popFromActiveWorkout(navController) },
        clockMillis = clockMillis,
        gymExperienceMode = gymExperienceMode,
        onOpenFeedback = coachCallbacks.onOpenFeedback,
        exerciseCoachNotesByExerciseId = coachCallbacks.coachUiState.exerciseNotesByExerciseId,
    )
    if (showIncompleteFinishDialog) {
        IncompleteSetsFinishDialog(
            completedSets = completedSets,
            totalSets = totalSets,
            onConfirmFinishEarly = {
                showIncompleteFinishDialog = false
                coachCallbacks.strengthCallbacks.onRequestFinish()
            },
            onDismiss = { showIncompleteFinishDialog = false },
        )
    }
}

/**
 * Counts `(completedSets, totalSets)` across all exercise blocks in [session].
 *
 * @param session Live [ActiveWorkoutSession] being logged.
 */
private fun countSessionSetCompletion(session: ActiveWorkoutSession): Pair<Int, Int> {
    val allSets = session.exerciseGroups.flatMap { group -> group.sets }
    return allSets.count(LoggedStrengthSet::isCompleted) to allSets.size
}

/**
 * Centered Material 3 confirmation dialog guarding against accidental mid-workout finishes when
 * unchecked sets remain.
 *
 * @param completedSets Count of checked-off sets in the live workout.
 * @param totalSets Total programmed sets in the live workout.
 * @param onConfirmFinishEarly Callback completing the workout despite unchecked sets.
 * @param onDismiss Callback returning the athlete to the active workout logger.
 */
@Composable
private fun IncompleteSetsFinishDialog(
    completedSets: Int,
    totalSets: Int,
    onConfirmFinishEarly: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("finish_incomplete_sets_dialog"),
        title = { Text(text = "Finish Workout Early?") },
        text = { Text(text = "$completedSets of $totalSets sets completed — finish early or keep lifting?") },
        confirmButton = {
            Button(
                onClick = onConfirmFinishEarly,
                modifier = Modifier
                    .defaultMinSize(minHeight = DialogButtonMinHeight)
                    .testTag("finish_early_confirm_button"),
            ) {
                Text(text = "Finish Early")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .defaultMinSize(minHeight = DialogButtonMinHeight)
                    .testTag("finish_incomplete_dismiss_button"),
            ) {
                Text(text = "Keep Lifting")
            }
        },
    )
}

/**
 * Hosts the full-screen [TemplateStudioScreen] inside [FitNavHost] and returns cleanly to Strength
 * when closed or after saving clears `studioDraft`.
 *
 * @param navController Active [NavHostController] managing studio entry and exit pops.
 * @param coachCallbacks [ShellCoachCallbacks] supplying `strengthViewState` and studio callbacks.
 */
@Composable
private fun TemplateStudioDestination(
    navController: NavHostController,
    coachCallbacks: ShellCoachCallbacks,
) {
    val strengthState = coachCallbacks.strengthViewState
    val studioDraft = strengthState.studioDraft
    if (studioDraft == null) {
        LaunchedEffect(Unit) {
            popFromTemplateStudio(navController)
        }
        return
    }
    val baseStudioCallbacks = coachCallbacks.strengthCallbacks.studioCallbacks
    val closeStudioAndPop: () -> Unit = {
        baseStudioCallbacks.onCloseStudio()
        popFromTemplateStudio(navController)
    }
    BackHandler(onBack = closeStudioAndPop)
    val studioCallbacksWithNavPop = baseStudioCallbacks.copy(
        onCloseStudio = closeStudioAndPop,
    )
    TemplateStudioScreen(
        draft = studioDraft,
        availableExercises = strengthState.exercises,
        callbacks = studioCallbacksWithNavPop,
        onOpenFeedback = coachCallbacks.onOpenFeedback,
    )
}

/**
 * Hosts [TodayScreen] inside [FitNavHost], evaluating unified [HybridTodaySummary] readiness,
 * next-recommended strength template rotation, pull-to-refresh sync, and tab/detail transitions.
 *
 * @param navController Active [NavHostController] executing navigation actions.
 * @param settings Current [UserSettings] snapshot.
 * @param runsUiState Current [RunsUiState] supplying analyzed runs, sync status, and weekly run count.
 * @param coachCallbacks [ShellCoachCallbacks] providing Strength templates, completed lifts, and start action.
 * @param onLaunchNrc Callback invoked when launching Nike Run Club.
 * @param onSyncRuns Callback invoked when pulling to refresh runs on Today.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds.
 */
@Composable
private fun TodayDestination(
    navController: NavHostController,
    settings: UserSettings,
    runsUiState: RunsUiState,
    coachCallbacks: ShellCoachCallbacks,
    onLaunchNrc: () -> Unit,
    onSyncRuns: () -> Unit,
    clockMillis: () -> Long,
) {
    val strengthState = coachCallbacks.strengthViewState
    val hybridSummary = evaluateTodayHybridSummary(
        runsUiState = runsUiState,
        completedSessions = strengthState.completedSessions,
        settings = settings,
        clockMillis = clockMillis,
    )
    val preRunBriefing = resolveShellPreRunBriefing(
        settings = settings,
        runsUiState = runsUiState,
        coachUiState = coachCallbacks.coachUiState,
        fatigueWarning = hybridSummary.fatigueWarning,
        clockMillis = clockMillis,
    )
    val nextRecommendedTemplate = resolveNextRecommendedTemplate(
        templates = strengthState.templates,
        completedSessions = strengthState.completedSessions,
    )
    val nextLiftStatus = nextRecommendedTemplate?.let { template ->
        strengthState.continuityByTemplateId[template.templateId]
    }
    TodayScreen(
        settings = settings,
        onNavigateToRuns = { navigateToTopLevelTab(navController, TopLevelTab.RUNS) },
        onNavigateToStrength = { navigateToTopLevelTab(navController, TopLevelTab.STRENGTH) },
        completedWorkoutsThisWeek = hybridSummary.completedWorkoutsThisWeek,
        latestRun = runsUiState.latestRun,
        onLaunchNrc = onLaunchNrc,
        onOpenRunDetail = { sessionId -> navigateToRunDetail(navController, sessionId) },
        hybridSummary = hybridSummary,
        nextRecommendedTemplate = nextRecommendedTemplate,
        onStartNextLift = { templateId ->
            navigateToTopLevelTab(navController, TopLevelTab.STRENGTH)
            coachCallbacks.strengthCallbacks.onStartSafeDefaultTemplate(templateId)
            if (strengthState.activeSession != null) {
                navigateToActiveWorkout(navController)
            }
        },
        isSyncingRuns = runsUiState.isSyncing,
        onSyncRuns = onSyncRuns,
        preRunBriefing = preRunBriefing,
        nextLiftStatus = nextLiftStatus,
        onCustomizeNextLift = { templateId ->
            navigateToTopLevelTab(navController, TopLevelTab.STRENGTH)
            coachCallbacks.strengthCallbacks.onOpenTailorSheet(templateId, false)
        },
        onDismissRunCue = coachCallbacks.onDismissRunCue,
        activeWorkoutTitle = strengthState.activeSession?.title,
        onResumeActiveWorkout = { navigateToActiveWorkout(navController) },
        analyzedRuns = runsUiState.analyzedRuns,
        completedStrengthSessions = strengthState.completedSessions,
        clockMillis = clockMillis,
    )
}

/**
 * Evaluates [HybridTodaySummary] while reconciling any injected historical or future test clocks
 * in [RunsUiState.currentWeekRunCount] without altering real wall-clock `> 36h` fatigue expiry.
 *
 * @param runsUiState Current [RunsUiState] containing analyzed runs and weekly run count.
 * @param completedSessions Completed Room strength sessions newest first.
 * @param settings Active [UserSettings] supplying weekly goal and Zone 2 BPM bounds.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds.
 */
private fun evaluateTodayHybridSummary(
    runsUiState: RunsUiState,
    completedSessions: List<CompletedStrengthWorkoutSummary>,
    settings: UserSettings,
    clockMillis: () -> Long = System::currentTimeMillis,
): HybridTodaySummary {
    val latestRunTimestamp = runsUiState.analyzedRuns.maxOfOrNull { run -> run.startTimeEpochMillis } ?: NO_WORKOUT_TIMESTAMP_MILLIS
    val latestStrengthTimestamp = completedSessions.maxOfOrNull { session -> session.completedAtEpochMillis } ?: NO_WORKOUT_TIMESTAMP_MILLIS
    val latestWorkoutTimestamp = maxOf(latestRunTimestamp, latestStrengthTimestamp)
    val referenceMillis = maxOf(clockMillis(), latestWorkoutTimestamp)
    val evaluated = HybridReadinessAnalyzer.evaluate(
        runs = runsUiState.analyzedRuns,
        completedStrengthSessions = completedSessions,
        settings = settings,
        nowEpochMillis = referenceMillis,
    )
    val reconciledWeekRuns = maxOf(evaluated.currentWeekRuns, runsUiState.currentWeekRunCount)
    if (reconciledWeekRuns == evaluated.currentWeekRuns) return evaluated
    return evaluated.copy(
        currentWeekRuns = reconciledWeekRuns,
        currentWeekGoalMet = (reconciledWeekRuns + evaluated.currentWeekStrengthSessions) >= settings.weeklyGoalSessions,
    )
}

/**
 * Selects the next [WorkoutTemplate] in rotation after the athlete's most recently completed session,
 * wrapping around to the start of [templates] or returning `null` if no active templates exist.
 *
 * @param templates Ordered list of active [WorkoutTemplate] routines.
 * @param completedSessions Completed strength workout summaries ordered newest first.
 */
private fun resolveNextRecommendedTemplate(
    templates: List<WorkoutTemplate>,
    completedSessions: List<CompletedStrengthWorkoutSummary>,
): WorkoutTemplate? {
    if (templates.isEmpty()) return null
    val lastTemplateId = completedSessions.firstOrNull()?.sourceTemplateId ?: return templates.first()
    val lastIndex = templates.indexOfFirst { template -> template.templateId == lastTemplateId }
    if (lastIndex < FIRST_TEMPLATE_INDEX) return templates.first()
    val nextIndex = (lastIndex + NEXT_TEMPLATE_STEP) % templates.size
    return templates[nextIndex]
}

/**
 * Hosts [RunsScreen] inside [FitNavHost] and wires stage, sync, NRC, pre-run briefing, and detail actions.
 *
 * @param navController Active [NavHostController] executing navigation actions.
 * @param uiState Current [SettingsUiState] snapshot.
 * @param runsUiState Current [RunsUiState] snapshot.
 * @param coachCallbacks [ShellCoachCallbacks] supplying Coach cues, body notes, and strength fatigue state.
 * @param onSelectRunningStage Callback invoked when toggling [RunningStage].
 * @param onHealthConnectAction Callback invoked from the Health Connect readiness CTA.
 * @param onLaunchNrc Callback invoked when launching Nike Run Club.
 * @param onSyncRuns Callback invoked when tapping `"Sync"`.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds.
 */
@Composable
private fun RunsDestination(
    navController: NavHostController,
    uiState: SettingsUiState,
    runsUiState: RunsUiState,
    coachCallbacks: ShellCoachCallbacks,
    onSelectRunningStage: (RunningStage) -> Unit,
    onHealthConnectAction: () -> Unit,
    onLaunchNrc: () -> Unit,
    onSyncRuns: () -> Unit,
    clockMillis: () -> Long,
) {
    val hybridSummary = evaluateTodayHybridSummary(
        runsUiState = runsUiState,
        completedSessions = coachCallbacks.strengthViewState.completedSessions,
        settings = uiState.settings,
        clockMillis = clockMillis,
    )
    val preRunBriefing = resolveShellPreRunBriefing(
        settings = uiState.settings,
        runsUiState = runsUiState,
        coachUiState = coachCallbacks.coachUiState,
        fatigueWarning = hybridSummary.fatigueWarning,
        clockMillis = clockMillis,
    )
    val runCoachNotes = remember(
        runsUiState.analyzedRuns,
        coachCallbacks.coachUiState.threadsByWorkoutKey,
        coachCallbacks.coachUiState.runThreadMetadata,
    ) {
        runsUiState.analyzedRuns.mapNotNull { run ->
            coachCallbacks.coachUiState.runCoachSnippetFor(run)?.let { snippet ->
                run.sessionId to snippet
            }
        }.toMap()
    }
    RunsScreen(
        settings = uiState.settings,
        healthPermissions = uiState.healthPermissions,
        onSelectRunningStage = onSelectRunningStage,
        onHealthConnectAction = onHealthConnectAction,
        runsUiState = runsUiState,
        onLaunchNrc = onLaunchNrc,
        onSyncRuns = onSyncRuns,
        onOpenRunDetail = { sessionId -> navigateToRunDetail(navController, sessionId) },
        preRunBriefing = preRunBriefing,
        coachNotesBySessionId = runCoachNotes,
    )
}

/**
 * Resolves the single authoritative [PreRunBriefing] shared across `TodayScreen` and `RunsScreen`,
 * honoring [CoachUiState.isRunCueDismissed] and [CoachUiState.dismissedRunWorkoutKey] when matching
 * the latest qualifying run so dismissed cues stay hidden until a newer qualifying run syncs.
 *
 * @param settings Active [UserSettings] supplying Zone 2 BPM bounds and running stage.
 * @param runsUiState Current [RunsUiState] supplying analyzed runs.
 * @param coachUiState Current [CoachUiState] supplying Coach cues, dismissal state, and body notes.
 * @param fatigueWarning Optional active [LowerBodyFatigueWarning] from recent heavy lower-body lifts.
 * @param clockMillis Clock provider returning current UTC epoch milliseconds.
 */
private fun resolveShellPreRunBriefing(
    settings: UserSettings,
    runsUiState: RunsUiState,
    coachUiState: CoachUiState,
    fatigueWarning: LowerBodyFatigueWarning?,
    clockMillis: () -> Long = System::currentTimeMillis,
): PreRunBriefing {
    val latestRunTimestamp = runsUiState.analyzedRuns.maxOfOrNull { run -> run.startTimeEpochMillis }
        ?: NO_WORKOUT_TIMESTAMP_MILLIS
    val referenceMillis = maxOf(clockMillis(), latestRunTimestamp)
    val autoCue = NextRunFocusEngine.buildAutoCue(
        runs = runsUiState.analyzedRuns,
        zone2FloorBpm = settings.zone2FloorBpm,
        zone2CeilingBpm = settings.zone2CeilingBpm,
        runningStage = settings.runningStage,
        nowEpochMillis = referenceMillis,
    )
    val latestQualifyingRun = autoCue?.let { cue ->
        runsUiState.analyzedRuns.firstOrNull { run -> run.sessionId == cue.sourceSessionId }
    }
    val isDismissedForLatestRun = coachUiState.isRunCueDismissed &&
        latestQualifyingRun != null &&
        (
            isDismissedRunMatch(latestQualifyingRun, coachUiState.dismissedRunWorkoutKey) ||
                (coachUiState.dismissedRunCueUpdatedAtMillis != null &&
                    coachUiState.dismissedRunCueUpdatedAtMillis >= latestQualifyingRun.startTimeEpochMillis)
            )
    return NextRunFocusEngine.resolvePreRunBriefing(
        autoCue = if (isDismissedForLatestRun) null else autoCue,
        coachCue = if (isDismissedForLatestRun) null else coachUiState.activeRunFocusCue,
        latestQualifyingRun = latestQualifyingRun,
        fatigueWarning = fatigueWarning,
        bodyNote = coachUiState.activeBodyNote,
        zone2FloorBpm = settings.zone2FloorBpm,
        zone2CeilingBpm = settings.zone2CeilingBpm,
        nowEpochMillis = referenceMillis,
    )
}

/**
 * Checks whether [run] (or any of its deduplicated alias IDs) matches [dismissedRunWorkoutKey].
 *
 * @param run Latest qualifying [AnalyzedRun] being evaluated for pre-run briefing.
 * @param dismissedRunWorkoutKey Persisted `"run:<sessionId>"` workout key marked dismissed, if any.
 */
private fun isDismissedRunMatch(
    run: AnalyzedRun,
    dismissedRunWorkoutKey: String?,
): Boolean {
    if (dismissedRunWorkoutKey.isNullOrBlank()) return false
    val candidateKeys = (listOf(run.sessionId) + run.aliasSessionIds).map(RunCoachContext::buildRunWorkoutKey)
    return dismissedRunWorkoutKey in candidateKeys
}

/**
 * Resolves the target [AnalyzedRun] from [backStackEntry] and renders [RunDetailScreen] with its
 * interactive Cloud Gemini Run Coach card, or shows [MissingRunDetailFallback] if absent.
 *
 * @param backStackEntry Navigation entry carrying [AppRoutes.SESSION_ID_ARG].
 * @param navController Active [NavHostController] for opening Settings from the coach card.
 * @param settings Active [UserSettings] passed to [RunDetailScreen] and [RunCoachContext].
 * @param runsUiState Active [RunsUiState] supplying analyzed runs and Base-Builder progression.
 * @param onBackClick Callback invoked to return to the previous screen.
 * @param onSaveRunAnnotation Callback invoked with `(sessionId, runTag, notes)` when saving.
 * @param coachCallbacks [ShellCoachCallbacks] wiring Cloud Gemini AI Coach state and actions.
 */
@Composable
private fun RunDetailDestination(
    backStackEntry: NavBackStackEntry,
    navController: NavHostController,
    settings: UserSettings,
    runsUiState: RunsUiState,
    onBackClick: () -> Unit,
    onSaveRunAnnotation: (String, RunTag, String) -> Unit,
    coachCallbacks: ShellCoachCallbacks,
) {
    val rawArg = backStackEntry.arguments?.getString(AppRoutes.SESSION_ID_ARG)
    val run = findAnalyzedRun(rawArg, runsUiState.analyzedRuns) ?: run {
        MissingRunDetailFallback(onBackClick = onBackClick)
        return
    }
    val runCoachContext = buildRunDetailCoachContext(run, settings, runsUiState)
    val coachState = coachCallbacks.coachUiState
    RunDetailScreen(
        run = run,
        settings = settings,
        onBackClick = onBackClick,
        onSaveAnnotation = { tag, notes -> onSaveRunAnnotation(run.sessionId, tag, notes) },
        onOpenFeedback = coachCallbacks.onOpenFeedback,
        coachContent = {
            WorkoutCoachCard(
                context = runCoachContext,
                messages = coachState.messagesFor(runCoachContext),
                isLoading = coachState.isLoading(runCoachContext),
                errorMessage = coachState.errorFor(runCoachContext),
                apiKeyStatus = coachState.apiKeyStatus,
                activeModel = settings.coachModel,
                onAskCoach = { prompt -> coachCallbacks.onAskCoach(runCoachContext, prompt) },
                onShareToGeminiApp = coachCallbacks.onShareText,
                onOpenSettings = { navigateToTopLevelTab(navController, TopLevelTab.SETTINGS) },
                onClearThread = { coachCallbacks.onClearCoachThread(runCoachContext) },
                onRetryLastPrompt = { coachCallbacks.onRetryCoachPrompt(runCoachContext) },
                onDismissError = { coachCallbacks.onDismissCoachError(runCoachContext) },
                onAcceptProposedRunFocus = coachCallbacks.onAcceptProposedRunFocus,
                onAcceptProposedStrengthSwap = coachCallbacks.onAcceptProposedStrengthSwap,
                onSaveBodyNote = coachCallbacks.onSaveBodyNote,
                activeRunFocusCue = coachState.activeRunFocusCue,
                strengthFocusByTemplateId = coachState.strengthFocusByTemplateId,
                acceptedSwapsByTemplateId = coachState.acceptedSwapsByTemplateId,
                activeBodyNote = coachState.activeBodyNote,
                isRunCueDismissed = coachState.isRunCueDismissed,
            )
        },
    )
}

/**
 * Assembles the [RunCoachContext] passed to [WorkoutCoachCard] on [RunDetailScreen].
 *
 * @param run Active [AnalyzedRun] opened by the athlete.
 * @param settings Active [UserSettings] providing Zone 2 bounds, stage, and athlete profile.
 * @param runsUiState Active [RunsUiState] providing recent run history and Base-Builder milestone state.
 */
private fun buildRunDetailCoachContext(
    run: AnalyzedRun,
    settings: UserSettings,
    runsUiState: RunsUiState,
): RunCoachContext = RunCoachContext(
    run = run,
    zone2FloorBpm = settings.zone2FloorBpm,
    zone2CeilingBpm = settings.zone2CeilingBpm,
    runningStage = settings.runningStage,
    baseBuilderProgress = runsUiState.baseBuilderProgress,
    recentRuns = runsUiState.analyzedRuns,
    athleteProfileSummary = settings.athleteProfileSummary,
)

/**
 * Fallback view displayed if [RunDetailDestination] cannot match a `sessionId` in memory.
 *
 * @param onBackClick Callback invoked when the user taps `"Back"` to pop the detail route.
 */
@Composable
private fun MissingRunDetailFallback(onBackClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(FallbackScreenPadding),
        verticalArrangement = Arrangement.spacedBy(FallbackItemSpacing, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Run session not found.",
            style = MaterialTheme.typography.titleMedium,
        )
        Button(onClick = onBackClick) {
            Text(text = "Back")
        }
    }
}

/**
 * Matches either the URI-decoded or raw [rawSessionId] route argument against each candidate's
 * primary `sessionId` or deduplicated `aliasSessionIds` in [analyzedRuns].
 *
 * @param rawSessionId Route argument extracted from [AppRoutes.SESSION_ID_ARG], if any.
 * @param analyzedRuns List of synced [AnalyzedRun] items to search.
 * @return Matching [AnalyzedRun], or `null` when not found.
 */
private fun findAnalyzedRun(
    rawSessionId: String?,
    analyzedRuns: List<AnalyzedRun>,
): AnalyzedRun? {
    if (rawSessionId.isNullOrEmpty()) return null
    val decodedId = Uri.decode(rawSessionId)
    return analyzedRuns.firstOrNull { candidate ->
        candidate.sessionId == decodedId ||
            candidate.sessionId == rawSessionId ||
            decodedId in candidate.aliasSessionIds ||
            rawSessionId in candidate.aliasSessionIds
    }
}

/**
 * Navigates to [AppRoutes.runDetail] for [sessionId] with single-top semantics.
 *
 * @param navController [NavHostController] executing the route push.
 * @param sessionId Unique Health Connect exercise session identifier.
 */
private fun navigateToRunDetail(
    navController: NavHostController,
    sessionId: String,
) {
    navController.navigate(AppRoutes.runDetail(sessionId)) {
        launchSingleTop = true
    }
}

/**
 * Navigates to the full-screen [AppRoutes.ACTIVE_WORKOUT] destination with single-top semantics.
 *
 * @param navController [NavHostController] executing the route push.
 */
private fun navigateToActiveWorkout(navController: NavHostController) {
    if (navController.currentBackStackEntry?.destination?.route == AppRoutes.ACTIVE_WORKOUT) return
    navController.navigate(AppRoutes.ACTIVE_WORKOUT) {
        launchSingleTop = true
    }
}

/**
 * Pops back from [AppRoutes.ACTIVE_WORKOUT] when active, falling back to [TopLevelTab.STRENGTH]
 * if no prior back-stack entry exists.
 *
 * @param navController [NavHostController] managing back-stack state.
 */
private fun popFromActiveWorkout(navController: NavHostController) {
    if (navController.currentBackStackEntry?.destination?.route != AppRoutes.ACTIVE_WORKOUT) return
    val popped = navController.popBackStack()
    if (!popped) {
        navigateToTopLevelTab(navController, TopLevelTab.STRENGTH)
    }
}

/**
 * Navigates to the full-screen [AppRoutes.TEMPLATE_STUDIO] destination with single-top semantics.
 *
 * @param navController [NavHostController] executing the route push.
 */
private fun navigateToTemplateStudio(navController: NavHostController) {
    navController.navigate(AppRoutes.TEMPLATE_STUDIO) {
        launchSingleTop = true
    }
}

/**
 * Pops back from [AppRoutes.TEMPLATE_STUDIO] when active, falling back to [TopLevelTab.STRENGTH]
 * if the studio route was entered without a prior back-stack entry.
 *
 * @param navController [NavHostController] managing back-stack state.
 */
private fun popFromTemplateStudio(navController: NavHostController) {
    if (navController.currentBackStackEntry?.destination?.route != AppRoutes.TEMPLATE_STUDIO) return
    val popped = navController.popBackStack()
    if (!popped) {
        navigateToTopLevelTab(navController, TopLevelTab.STRENGTH)
    }
}

/**
 * Navigates to [tab] using single-top semantics and state restoration across bottom tabs.
 *
 * @param navController [NavHostController] executing the navigation transition.
 * @param tab Target [TopLevelTab] destination.
 */
private fun navigateToTopLevelTab(
    navController: NavHostController,
    tab: TopLevelTab,
) {
    navController.navigate(tab.route) {
        popUpTo(navController.graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * Light-mode Pixel phone Compose Preview for [FitAppShell] showing the top Health Connect banner.
 */
@Preview(
    name = "Fit App Shell - Light",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun FitAppShellLightPreview() {
    FitTheme(darkTheme = false) {
        FitAppShell(
            uiState = SettingsUiState(
                healthPermissions = HealthPermissionState(
                    availability = HealthConnectAvailability.AVAILABLE,
                    grantedPermissions = emptySet(),
                ),
            ),
        )
    }
}

/**
 * Dark-mode Pixel phone Compose Preview for [FitAppShell] when all permissions are granted.
 */
@Preview(
    name = "Fit App Shell - Dark",
    widthDp = PREVIEW_WIDTH_DP,
    heightDp = PREVIEW_HEIGHT_DP,
    showBackground = true,
)
@Composable
private fun FitAppShellDarkPreview() {
    FitTheme(darkTheme = true) {
        FitAppShell(
            uiState = SettingsUiState(
                healthPermissions = HealthPermissionState(
                    availability = HealthConnectAvailability.AVAILABLE,
                    grantedPermissions = HealthConnectPermissions.REQUIRED_PERMISSIONS,
                ),
            ),
        )
    }
}
