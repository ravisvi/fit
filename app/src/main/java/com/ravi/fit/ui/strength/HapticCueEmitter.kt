package com.ravi.fit.ui.strength

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager

/**
 * Haptics-only alert emitter used by rest timers and timed-circuit transitions, strictly obeying
 * the Zero Audio Focus policy so Nike Run Club, Spotify, and podcasts are never interrupted.
 */
fun interface HapticCueEmitter {
    /**
     * Emits a crisp tactile double-pulse alerting the athlete that a rest or circuit interval ended.
     */
    fun triggerTimerCompletedBuzz()
}

/**
 * Production [HapticCueEmitter] driving the Pixel phone haptic motor via [VibratorManager] and
 * [VibrationEffect] with zero audio-focus or sound APIs.
 *
 * @property context Android [Context] resolving the system [VibratorManager].
 */
class AndroidVibrationCueEmitter(
    private val context: Context,
) : HapticCueEmitter {

    /**
     * Plays a two-pulse [VibrationEffect] waveform when hardware vibration is supported.
     */
    override fun triggerTimerCompletedBuzz() {
        val appContext = context.applicationContext ?: context
        val manager = appContext.getSystemService(VibratorManager::class.java) ?: return
        val vibrator = manager.defaultVibrator
        if (!vibrator.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(PULSE_TIMINGS_MILLIS, PULSE_AMPLITUDES, NO_REPEAT_INDEX)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attributes = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_ALARM)
                .build()
            vibrator.vibrate(effect, attributes)
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect)
        }
    }

    /**
     * Tactile double-pulse waveform constants (`buzz 140ms -> pause 90ms -> buzz 220ms`).
     */
    companion object {
        private val PULSE_TIMINGS_MILLIS: LongArray = longArrayOf(0L, 140L, 90L, 220L)
        private val PULSE_AMPLITUDES: IntArray = intArrayOf(0, 220, 0, 255)
        private const val NO_REPEAT_INDEX: Int = -1
    }
}
