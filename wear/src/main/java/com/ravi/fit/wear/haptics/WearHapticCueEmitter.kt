package com.ravi.fit.wear.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Tactile-only wrist alert emitter for gym rest-timer completion.
 * Strictly obeys the Zero Audio Focus policy (no audio, media, or tone APIs).
 */
fun interface WearHapticCueEmitter {
    /**
     * Emits a distinct double-pulse wrist vibration when a rest timer completes.
     */
    fun buzzTimerCompleted()
}

/**
 * Production [WearHapticCueEmitter] driving the Pixel Watch haptic actuator via [VibrationEffect].
 *
 * @property context Android [Context] resolving the system vibrator service.
 */
class AndroidWearHapticCueEmitter(
    private val context: Context,
) : WearHapticCueEmitter {

    /**
     * Plays a crisp two-pulse waveform vibration on the watch wrist.
     */
    override fun buzzTimerCompleted() {
        val appContext = context.applicationContext ?: context
        val vibrator = resolveVibrator(appContext) ?: return
        if (!vibrator.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(PULSE_TIMINGS_MILLIS, PULSE_AMPLITUDES, NO_REPEAT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_ALARM)
                .build()
            vibrator.vibrate(effect, attrs)
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect)
        }
    }

    /**
     * Resolves the platform [Vibrator] across Android API 30+ (`Vibrator`) and 31+ (`VibratorManager`).
     *
     * @param appContext Application-scoped [Context].
     */
    private fun resolveVibrator(appContext: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Vibrator::class.java)
        }
    }

    /** Waveform constants for wrist rest-timer buzzes. */
    companion object {
        private val PULSE_TIMINGS_MILLIS: LongArray = longArrayOf(0L, 180L, 100L, 260L)
        private val PULSE_AMPLITUDES: IntArray = intArrayOf(0, 230, 0, 255)
        private const val NO_REPEAT: Int = -1
    }
}
