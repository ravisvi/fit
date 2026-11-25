package com.ravi.fit.data.launcher

import android.app.Application
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Robolectric unit tests verifying [NrcLauncher] and [AndroidNrcIntentGateway] across installed-app
 * handoff, Play Store `market://` deep-link fallback, HTTPS browser fallback, and total failure paths.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NrcLauncherTest {

    /**
     * Verifies [NrcLauncher.launchNikeRunClub] launches `com.nike.plusgps` directly and skips Play Store
     * fallbacks when Nike Run Club is installed and starts cleanly.
     */
    @Test
    fun launchNikeRunClub_whenNrcInstalledAndStartsCleanly_returnsLaunchedNrcApp() {
        val nrcIntent = createSampleNrcIntent()
        val gateway = FakeNrcIntentGateway(
            resolvedNrcIntent = nrcIntent,
            intentPredicate = { intent -> intent === nrcIntent },
        )
        val launcher = NrcLauncher(gateway)

        val outcome = launcher.launchNikeRunClub()

        assertEquals(NrcLaunchOutcome.LAUNCHED_NRC_APP, outcome)
        assertEquals(1, gateway.resolveCallCount)
        assertEquals(listOf(nrcIntent), gateway.attemptedIntents)
    }

    /**
     * Verifies [NrcLauncher.launchNikeRunClub] opens `market://details?id=com.nike.plusgps` when Nike Run
     * Club is not installed (`resolveNrcLaunchIntent() == null`).
     */
    @Test
    fun launchNikeRunClub_whenNrcNotInstalled_fallsBackToPlayStoreMarketUri() {
        val gateway = FakeNrcIntentGateway(
            resolvedNrcIntent = null,
            intentPredicate = { intent -> intent.dataString == EXPECTED_MARKET_URI },
        )
        val launcher = NrcLauncher(gateway)

        val outcome = launcher.launchNikeRunClub()

        assertEquals(NrcLaunchOutcome.OPENED_PLAY_STORE, outcome)
        assertEquals(1, gateway.attemptedIntents.size)
        assertViewIntentUri(gateway.attemptedIntents.single(), EXPECTED_MARKET_URI)
    }

    /**
     * Verifies [NrcLauncher.launchNikeRunClub] falls back to the HTTPS Play Store listing when Nike Run
     * Club is missing and the `market://` handler returns `false`.
     */
    @Test
    fun launchNikeRunClub_whenMarketUriHandlerFails_fallsBackToPlayStoreWebUri() {
        val gateway = FakeNrcIntentGateway(
            resolvedNrcIntent = null,
            intentPredicate = { intent -> intent.dataString == EXPECTED_WEB_URI },
        )
        val launcher = NrcLauncher(gateway)

        val outcome = launcher.launchNikeRunClub()

        assertEquals(NrcLaunchOutcome.OPENED_PLAY_STORE, outcome)
        assertEquals(2, gateway.attemptedIntents.size)
        assertViewIntentUri(gateway.attemptedIntents[0], EXPECTED_MARKET_URI)
        assertViewIntentUri(gateway.attemptedIntents[1], EXPECTED_WEB_URI)
    }

    /**
     * Verifies [NrcLauncher.launchNikeRunClub] falls back to Play Store when a resolved NRC launch intent
     * fails to start (`startExternalIntent` returns `false`).
     */
    @Test
    fun launchNikeRunClub_whenInstalledNrcStartReturnsFalse_fallsBackToPlayStore() {
        val nrcIntent = createSampleNrcIntent()
        val gateway = FakeNrcIntentGateway(
            resolvedNrcIntent = nrcIntent,
            intentPredicate = { intent -> intent.dataString == EXPECTED_MARKET_URI },
        )
        val launcher = NrcLauncher(gateway)

        val outcome = launcher.launchNikeRunClub()

        assertEquals(NrcLaunchOutcome.OPENED_PLAY_STORE, outcome)
        assertEquals(2, gateway.attemptedIntents.size)
        assertEquals(nrcIntent, gateway.attemptedIntents[0])
        assertViewIntentUri(gateway.attemptedIntents[1], EXPECTED_MARKET_URI)
    }

    /**
     * Verifies [NrcLauncher.launchNikeRunClub] returns [NrcLaunchOutcome.LAUNCH_FAILED] when the NRC
     * launch intent returns `false` and both Play Store fallbacks also fail.
     */
    @Test
    fun launchNikeRunClub_whenNrcLaunchReturnsFalseAndBothStoreFallbacksFail_returnsLaunchFailed() {
        val nrcIntent = createSampleNrcIntent()
        val gateway = FakeNrcIntentGateway(
            resolvedNrcIntent = nrcIntent,
            intentPredicate = { false },
        )
        val launcher = NrcLauncher(gateway)

        val outcome = launcher.launchNikeRunClub()

        assertEquals(NrcLaunchOutcome.LAUNCH_FAILED, outcome)
        assertEquals(3, gateway.attemptedIntents.size)
        assertEquals(nrcIntent, gateway.attemptedIntents[0])
        assertViewIntentUri(gateway.attemptedIntents[1], EXPECTED_MARKET_URI)
        assertViewIntentUri(gateway.attemptedIntents[2], EXPECTED_WEB_URI)
    }

    /**
     * Verifies [AndroidNrcIntentGateway] catches `ActivityNotFoundException` when activity resolution
     * throws and causes [NrcLauncher.launchNikeRunClub] to return [NrcLaunchOutcome.LAUNCH_FAILED].
     */
    @Test
    fun launchNikeRunClub_whenAndroidGatewayThrowsActivityNotFoundForAllTargets_returnsLaunchFailed() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(application).checkActivities(true)
        val gateway = AndroidNrcIntentGateway(application)

        val directNrcStarted = gateway.startExternalIntent(createSampleNrcIntent())
        val outcome = NrcLauncher(gateway).launchNikeRunClub()

        assertFalse(directNrcStarted)
        assertEquals(NrcLaunchOutcome.LAUNCH_FAILED, outcome)
    }

    /**
     * Verifies [AndroidNrcIntentGateway.startExternalIntent] attaches [Intent.FLAG_ACTIVITY_NEW_TASK]
     * when starting an external activity on an application context.
     */
    @Test
    fun androidNrcIntentGateway_startExternalIntent_addsNewTaskFlagAndStartsActivity() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val gateway = AndroidNrcIntentGateway(application)

        val started = gateway.startExternalIntent(createSampleNrcIntent())
        val launchedIntent = checkNotNull(shadowOf(application).nextStartedActivity)

        assertTrue(started)
        assertTrue((launchedIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    /**
     * Builds a representative main launcher [Intent] targeting [NrcLauncher.NRC_PACKAGE_NAME].
     */
    private fun createSampleNrcIntent(): Intent {
        return Intent(Intent.ACTION_MAIN).setPackage(NrcLauncher.NRC_PACKAGE_NAME)
    }

    /**
     * Asserts that [intent] is an [Intent.ACTION_VIEW] intent pointing to [expectedUri].
     *
     * @param intent Captured [Intent] under verification.
     * @param expectedUri Expected URI string in [Intent.getDataString].
     */
    private fun assertViewIntentUri(intent: Intent, expectedUri: String) {
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(expectedUri, intent.dataString)
    }

    /**
     * Expected Play Store URI constants verified by [NrcLauncherTest].
     */
    companion object {
        /** Expected native Google Play Store `market://` URI for Nike Run Club. */
        private const val EXPECTED_MARKET_URI: String = "market://details?id=com.nike.plusgps"

        /** Expected browser HTTPS Google Play Store URI for Nike Run Club. */
        private const val EXPECTED_WEB_URI: String =
            "https://play.google.com/store/apps/details?id=com.nike.plusgps"
    }
}

/**
 * Configurable [NrcIntentGateway] test double recording resolution and external launch attempts.
 *
 * @property resolvedNrcIntent Launch [Intent] returned by [resolveNrcLaunchIntent], or `null` if absent.
 * @property intentPredicate Decides whether [startExternalIntent] succeeds (`true`) for a given [Intent].
 */
private class FakeNrcIntentGateway(
    private val resolvedNrcIntent: Intent?,
    private val intentPredicate: (Intent) -> Boolean,
) : NrcIntentGateway {

    /** Number of times [resolveNrcLaunchIntent] was invoked. */
    var resolveCallCount: Int = 0
        private set

    /** Backing list storing external [Intent] instances passed to [startExternalIntent]. */
    private val _attemptedIntents = mutableListOf<Intent>()

    /** Chronological list of external [Intent] instances passed to [startExternalIntent]. */
    val attemptedIntents: List<Intent>
        get() = _attemptedIntents.toList()

    /**
     * Increments [resolveCallCount] and returns [resolvedNrcIntent].
     */
    override fun resolveNrcLaunchIntent(): Intent? {
        resolveCallCount += 1
        return resolvedNrcIntent
    }

    /**
     * Records [intent] in [attemptedIntents] and evaluates [intentPredicate].
     *
     * @param intent External [Intent] requested for launch.
     */
    override fun startExternalIntent(intent: Intent): Boolean {
        _attemptedIntents.add(intent)
        return intentPredicate(intent)
    }
}
