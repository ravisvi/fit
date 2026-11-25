package com.ravi.fit.data.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Represents the result of attempting a 1-tap handoff to the Nike Run Club application.
 */
enum class NrcLaunchOutcome {
    /** Nike Run Club was installed and launched directly on the device. */
    LAUNCHED_NRC_APP,

    /** Nike Run Club was not installed, so Google Play Store (app or web) was opened instead. */
    OPENED_PLAY_STORE,

    /** Neither Nike Run Club nor any Play Store fallback intent could be started. */
    LAUNCH_FAILED,
}

/**
 * Thin Android intent boundary abstracting package resolution and activity launches for testability.
 */
interface NrcIntentGateway {
    /**
     * Resolves the main launcher [Intent] for Nike Run Club if the package is installed, or `null` otherwise.
     */
    fun resolveNrcLaunchIntent(): Intent?

    /**
     * Attempts to start [intent] outside the current activity stack, returning `true` when successful.
     *
     * @param intent External [Intent] to launch on the device.
     */
    fun startExternalIntent(intent: Intent): Boolean
}

/**
 * Production [NrcIntentGateway] backed by Android [Context] and `PackageManager`.
 *
 * @property context Android [Context] used to query `PackageManager` and start external activities.
 */
class AndroidNrcIntentGateway(
    private val context: Context,
) : NrcIntentGateway {

    /**
     * Queries `PackageManager` for the launch intent of [NrcLauncher.NRC_PACKAGE_NAME].
     */
    override fun resolveNrcLaunchIntent(): Intent? {
        return try {
            context.packageManager.getLaunchIntentForPackage(NrcLauncher.NRC_PACKAGE_NAME)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Adds [Intent.FLAG_ACTIVITY_NEW_TASK] to [intent] and starts it via [context], returning `false` on failure.
     *
     * @param intent External [Intent] to start in a new task.
     */
    override fun startExternalIntent(intent: Intent): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Coordinates the 1-tap Nike Run Club launcher with resilient Play Store market and web fallbacks.
 *
 * @property gateway Intent gateway used to resolve and launch external activities.
 */
class NrcLauncher(
    private val gateway: NrcIntentGateway,
) {

    /**
     * Launches Nike Run Club directly when installed, or falls back to Google Play Store (market then web).
     */
    fun launchNikeRunClub(): NrcLaunchOutcome {
        if (tryLaunchInstalledApp()) {
            return NrcLaunchOutcome.LAUNCHED_NRC_APP
        }
        if (tryLaunchStoreUri(PLAY_STORE_MARKET_URI) || tryLaunchStoreUri(PLAY_STORE_WEB_URI)) {
            return NrcLaunchOutcome.OPENED_PLAY_STORE
        }
        return NrcLaunchOutcome.LAUNCH_FAILED
    }

    /**
     * Resolves and starts the installed Nike Run Club launch intent if available.
     */
    private fun tryLaunchInstalledApp(): Boolean {
        val launchIntent = gateway.resolveNrcLaunchIntent() ?: return false
        return gateway.startExternalIntent(launchIntent)
    }

    /**
     * Builds an [Intent.ACTION_VIEW] intent for [uriString] and attempts to launch it via [gateway].
     *
     * @param uriString Target Play Store market or HTTPS listing URI string.
     */
    private fun tryLaunchStoreUri(uriString: String): Boolean {
        val storeIntent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString))
        return gateway.startExternalIntent(storeIntent)
    }

    /**
     * Package identifier and store fallback URI constants for Nike Run Club.
     */
    companion object {
        /** Official Android application package name for Nike Run Club. */
        const val NRC_PACKAGE_NAME: String = "com.nike.plusgps"

        /** Native Google Play Store market deep-link URI for Nike Run Club. */
        private const val PLAY_STORE_MARKET_URI: String = "market://details?id=$NRC_PACKAGE_NAME"

        /** Browser HTTPS Google Play Store fallback URI for Nike Run Club. */
        private const val PLAY_STORE_WEB_URI: String =
            "https://play.google.com/store/apps/details?id=$NRC_PACKAGE_NAME"
    }
}
