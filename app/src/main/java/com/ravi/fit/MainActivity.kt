package com.ravi.fit

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.compose.runtime.Composable
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.health.HealthPermissionState
import com.ravi.fit.ui.coach.CoachViewModel
import com.ravi.fit.ui.feedback.WindowScreenshotCapturer
import com.ravi.fit.ui.navigation.FitApp
import com.ravi.fit.ui.runs.RunsViewModel
import com.ravi.fit.ui.settings.SettingsViewModel
import com.ravi.fit.ui.strength.StrengthViewModel
import com.ravi.fit.ui.theme.FitTheme
import kotlinx.coroutines.launch

/**
 * Primary single-activity entry point hosting the Fit Material 3 Compose shell, splash screen,
 * 1-tap Nike Run Club launcher, and Android Health Connect permission + run sync lifecycle.
 */
class MainActivity : ComponentActivity() {
    private lateinit var appContainer: AppContainer
    private lateinit var runsViewModel: RunsViewModel

    /**
     * Installs the system splash screen, enables edge-to-edge rendering, initializes [AppContainer]
     * and [RunsViewModel], and mounts the [FitTheme] + [FitApp] Compose hierarchy.
     *
     * @param savedInstanceState Previously saved instance state bundle, or `null` on cold launch.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        appContainer = AppContainer(applicationContext)
        runsViewModel = ViewModelProvider(
            this,
            RunsViewModel.factory(
                appContainer.runRepository,
                appContainer.settingsRepository,
            ),
        )[RunsViewModel::class.java]
        setContent {
            MountFitRootContent()
        }
    }

    /**
     * Wires [SettingsViewModel], [RunsViewModel], Nike Run Club handoff, and the Health Connect
     * permission result contract inside [FitTheme].
     */
    @Composable
    private fun MountFitRootContent() {
        val settingsViewModel: SettingsViewModel = viewModel(
            factory = SettingsViewModel.factory(
                settingsRepository = appContainer.settingsRepository,
                healthConnectManager = appContainer.healthConnectManager,
                apiKeyVault = appContainer.apiKeyVault,
                gitHubTokenVault = appContainer.gitHubTokenVault,
                cloudAuthGateway = appContainer.cloudAuthGateway,
                syncEngine = appContainer.syncEngine,
            ),
        )
        val permissionLauncher = rememberLauncherForActivityResult(
            contract = HealthConnectManager.createPermissionRequestContract(),
            onResult = { granted -> handleHealthPermissionsResult(granted, settingsViewModel) },
        )
        MountThemedFitApp(settingsViewModel = settingsViewModel, permissionLauncher = permissionLauncher)
    }

    /**
     * Resolves [CoachViewModel] and [StrengthViewModel] and mounts [FitApp] inside [FitTheme].
     *
     * @param settingsViewModel Active [SettingsViewModel] instance.
     * @param permissionLauncher Registered [ActivityResultLauncher] for Health Connect permissions.
     */
    @Composable
    private fun MountThemedFitApp(
        settingsViewModel: SettingsViewModel,
        permissionLauncher: ActivityResultLauncher<Set<String>>,
    ) {
        val coachViewModel: CoachViewModel = viewModel(
            factory = CoachViewModel.factory(appContainer.coachRepository, appContainer.settingsRepository, appContainer.apiKeyVault),
        )
        val strengthViewModel: StrengthViewModel = viewModel(
            factory = StrengthViewModel.factory(
                repository = appContainer.strengthRepository,
                hapticCueEmitter = appContainer.hapticCueEmitter,
                coachRepository = appContainer.coachRepository,
                settingsRepository = appContainer.settingsRepository,
                apiKeyVault = appContainer.apiKeyVault,
                heartRateSource = appContainer.strengthHeartRateSource,
                healthConnectStrengthGateway = appContainer.healthConnectStrengthGateway,
                companionGateway = appContainer.strengthCompanionGateway,
            ),
        )
        FitTheme {
            FitApp(
                viewModel = settingsViewModel,
                onRequestHealthPermissions = { state -> handleHealthConnectAction(state, permissionLauncher) },
                runsViewModel = runsViewModel,
                coachViewModel = coachViewModel,
                strengthViewModel = strengthViewModel,
                onLaunchNrc = { appContainer.nrcLauncher.launchNikeRunClub() },
                onShareText = ::shareCoachWorkoutBrief,
                onSignInWithGoogle = { settingsViewModel.signInWithGoogle(this@MainActivity) },
                diagnosticLogBuffer = appContainer.diagnosticLogBuffer,
                onSubmitFeedback = { draft -> appContainer.gitHubFeedbackClient.submitFeedback(draft) },
                onShareFeedbackBundle = ::shareFeedbackDiagnosticBundle,
            )
        }
    }

    /**
     * Refreshes Health Connect availability and granted permissions whenever the user returns
     * to the activity, triggering an automatic run sync when read access is granted.
     */
    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            val permissionState = appContainer.healthConnectManager.refreshPermissionState()
            syncRunsIfPermitted(permissionState)
        }
    }

    /**
     * Applies newly granted Health Connect permissions to [settingsViewModel] and triggers
     * an immediate run sync when exercise read access is satisfied.
     *
     * @param grantedPermissions Permission strings returned by the Health Connect dialog.
     * @param settingsViewModel Active [SettingsViewModel] updating permission UI state.
     */
    private fun handleHealthPermissionsResult(
        grantedPermissions: Set<String>,
        settingsViewModel: SettingsViewModel,
    ) {
        settingsViewModel.onHealthPermissionsResult(grantedPermissions)
        syncRunsIfPermitted(appContainer.healthConnectManager.permissionState.value)
    }

    /**
     * Triggers [RunsViewModel.syncRuns] whenever [permissionState] permits reading exercise sessions.
     *
     * @param permissionState Current [HealthPermissionState] snapshot to inspect.
     */
    private fun syncRunsIfPermitted(permissionState: HealthPermissionState) {
        if (canSyncRuns(permissionState)) {
            runsViewModel.syncRuns()
        }
    }

    /**
     * Checks whether Health Connect is available and either all permissions or `READ_EXERCISE` is granted.
     *
     * @param permissionState Current [HealthPermissionState] snapshot.
     * @return `true` when Health Connect run sessions can be queried safely.
     */
    private fun canSyncRuns(permissionState: HealthPermissionState): Boolean {
        if (!permissionState.isAvailable) return false
        return permissionState.allPermissionsGranted ||
            HealthConnectPermissions.READ_EXERCISE in permissionState.grantedPermissions
    }

    /**
     * Routes the user's Health Connect CTA to the runtime permission dialog when available and
     * incomplete, or falls back gracefully to Health Connect settings / Google Play.
     *
     * @param permissionState Snapshot of current [HealthPermissionState].
     * @param permissionLauncher Registered [ActivityResultLauncher] for Health Connect permissions.
     */
    private fun handleHealthConnectAction(
        permissionState: HealthPermissionState,
        permissionLauncher: ActivityResultLauncher<Set<String>>,
    ) {
        if (permissionState.availability != HealthConnectAvailability.AVAILABLE) {
            launchProviderInstallOrSettings()
            return
        }
        if (permissionState.missingPermissions.isEmpty()) {
            launchIntentSafely(HealthConnectManager.buildHealthConnectSettingsIntent())
            return
        }
        launchPermissionDialogOrFallback(permissionState.missingPermissions, permissionLauncher)
    }

    /**
     * Launches the Health Connect runtime permission sheet, falling back to system settings
     * if the contract activity cannot be resolved.
     *
     * @param missingPermissions Unsatisfied Health Connect permission identifiers to request.
     * @param permissionLauncher Registered [ActivityResultLauncher] for Health Connect permissions.
     */
    private fun launchPermissionDialogOrFallback(
        missingPermissions: Set<String>,
        permissionLauncher: ActivityResultLauncher<Set<String>>,
    ) {
        try {
            permissionLauncher.launch(missingPermissions)
        } catch (_: ActivityNotFoundException) {
            launchIntentSafely(HealthConnectManager.buildHealthConnectSettingsIntent())
        }
    }

    /**
     * Attempts to open the Health Connect Play Store listing, falling back to system Health Connect
     * settings when Google Play is absent.
     */
    private fun launchProviderInstallOrSettings() {
        val launchedPlayStore = launchIntentSafely(HealthConnectManager.buildPlayStoreInstallIntent())
        if (!launchedPlayStore) {
            launchIntentSafely(HealthConnectManager.buildHealthConnectSettingsIntent())
        }
    }

    /**
     * Opens the Android system share sheet (`ACTION_SEND`) so the athlete can forward a workout
     * telemetry brief directly into the personal Google Gemini app (`ravitejasvi@gmail.com`).
     *
     * @param promptText Formatted plain-text workout summary and coaching prompt.
     */
    private fun shareCoachWorkoutBrief(promptText: String) {
        if (promptText.isBlank()) return
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = PLAIN_TEXT_MIME_TYPE
            putExtra(Intent.EXTRA_TEXT, promptText)
        }
        launchIntentSafely(Intent.createChooser(sendIntent, SHARE_CHOOSER_TITLE))
    }

    /**
     * Opens the Android system share sheet (`ACTION_SEND`) with a sanitized feedback bundle and
     * optional scoped `FileProvider` screenshot attachment when offline or without a GitHub token.
     *
     * @param bundleText Redacted plain-text feedback notes and diagnostic summary.
     * @param screenshotPngBytes Optional opt-in PNG bytes staged under `cacheDir/feedback_screenshots/`.
     */
    private fun shareFeedbackDiagnosticBundle(
        bundleText: String,
        screenshotPngBytes: ByteArray?,
    ) {
        if (bundleText.isBlank() && screenshotPngBytes == null) return
        val screenshotUri = screenshotPngBytes?.let { bytes ->
            WindowScreenshotCapturer.writeShareableScreenshotUri(applicationContext, bytes)
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = if (screenshotUri != null) PNG_MIME_TYPE else PLAIN_TEXT_MIME_TYPE
            putExtra(Intent.EXTRA_SUBJECT, FEEDBACK_SHARE_SUBJECT)
            putExtra(Intent.EXTRA_TEXT, bundleText)
            if (screenshotUri != null) {
                putExtra(Intent.EXTRA_STREAM, screenshotUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        launchIntentSafely(Intent.createChooser(sendIntent, FEEDBACK_SHARE_CHOOSER_TITLE))
    }

    /**
     * Starts [intent] safely without crashing if no matching system activity is installed.
     *
     * @param intent External [Intent] to launch.
     * @return `true` when the activity started, or `false` if [ActivityNotFoundException] occurred.
     */
    private fun launchIntentSafely(intent: Intent): Boolean {
        return try {
            startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    /**
     * Intent constants for external share actions.
     */
    companion object {
        private const val PLAIN_TEXT_MIME_TYPE: String = "text/plain"
        private const val PNG_MIME_TYPE: String = "image/png"
        private const val SHARE_CHOOSER_TITLE: String = "Open Workout Brief in Gemini"
        private const val FEEDBACK_SHARE_SUBJECT: String = "SimplyFit Feedback & Diagnostics"
        private const val FEEDBACK_SHARE_CHOOSER_TITLE: String = "Share SimplyFit Feedback Bundle"
    }
}
