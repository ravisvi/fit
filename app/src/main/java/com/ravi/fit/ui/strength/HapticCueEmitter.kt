package com.ravi.fit.ui.strength

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Tactile and opt-in sonification alert emitter used by rest timers and timed-circuit transitions.
 * Never acquires Android audio focus so Nike Run Club, Spotify, and podcasts are never paused or ducked.
 */
fun interface HapticCueEmitter {
    /**
     * Emits a crisp tactile double-pulse alerting the athlete that a rest or circuit interval ended.
     */
    fun triggerTimerCompletedBuzz()

    /**
     * Emits an opt-in lightweight 5-second pre-warning cue without acquiring Android audio focus.
     */
    fun triggerFiveSecondCountdownCue() {}
}

/**
 * Production [HapticCueEmitter] driving the Pixel phone haptic motor via [VibratorManager] and
 * [VibrationEffect], plus an opt-in static [AudioTrack] sonification chime (`USAGE_ASSISTANCE_SONIFICATION`)
 * that mixes gently without acquiring audio focus.
 *
 * @property context Android [Context] resolving the system [VibratorManager].
 */
class AndroidVibrationCueEmitter(
    private val context: Context,
) : HapticCueEmitter {

    private var cachedCountdownTrack: AudioTrack? = null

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
     * Plays a short cosine-tapered `880 Hz` PCM chime on `USAGE_ASSISTANCE_SONIFICATION` via a
     * static [AudioTrack] without touching audio focus, swallowing device/test audio errors safely.
     */
    override fun triggerFiveSecondCountdownCue() {
        runCatching {
            val track = getOrCreateCountdownTrack() ?: return@runCatching
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
            track.reloadStaticData()
            track.play()
        }
    }

    /**
     * Lazily initializes and loads the static PCM chime [AudioTrack] for 5-second countdown alerts.
     *
     * @return Initialized static [AudioTrack], or `null` if the host environment cannot allocate audio hardware.
     */
    private fun getOrCreateCountdownTrack(): AudioTrack? {
        val existing = cachedCountdownTrack
        if (existing != null && existing.state == AudioTrack.STATE_INITIALIZED) {
            return existing
        }
        val pcmSamples = synthesizeCountdownChimePcm()
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(CHIME_SAMPLE_RATE_HZ)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setBufferSizeInBytes(pcmSamples.size * BYTES_PER_PCM16_SAMPLE)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            return null
        }
        track.write(pcmSamples, FIRST_SAMPLE_INDEX, pcmSamples.size)
        cachedCountdownTrack = track
        return track
    }

    /**
     * Tactile waveform and static sonification chime constants for [AndroidVibrationCueEmitter].
     */
    companion object {
        private val PULSE_TIMINGS_MILLIS: LongArray = longArrayOf(0L, 140L, 90L, 220L)
        private val PULSE_AMPLITUDES: IntArray = intArrayOf(0, 220, 0, 255)
        private const val NO_REPEAT_INDEX: Int = -1
        private const val CHIME_SAMPLE_RATE_HZ: Int = 24_000
        private const val CHIME_DURATION_MS: Int = 120
        private const val CHIME_FREQUENCY_HZ: Double = 880.0
        private const val CHIME_AMPLITUDE: Double = 0.28
        private const val FULL_CIRCLE_RADIANS: Double = 2.0 * PI
        private const val MILLIS_PER_SECOND: Int = 1_000
        private const val BYTES_PER_PCM16_SAMPLE: Int = 2
        private const val FIRST_SAMPLE_INDEX: Int = 0
        private const val HALF_ENVELOPE: Double = 0.5

        /**
         * Synthesizes a smooth Hann-windowed `880 Hz` PCM-16 chime lasting `120 ms` with zero clicks.
         *
         * @return 16-bit mono PCM sample array suitable for `AudioTrack.MODE_STATIC`.
         */
        internal fun synthesizeCountdownChimePcm(): ShortArray {
            val totalSamples = (CHIME_SAMPLE_RATE_HZ * CHIME_DURATION_MS) / MILLIS_PER_SECOND
            val denominator = (totalSamples - 1).coerceAtLeast(1).toDouble()
            return ShortArray(totalSamples) { index ->
                val phase = FULL_CIRCLE_RADIANS * CHIME_FREQUENCY_HZ * index / CHIME_SAMPLE_RATE_HZ
                val envelope = HALF_ENVELOPE * (1.0 - cos(FULL_CIRCLE_RADIANS * index / denominator))
                val sample = sin(phase) * envelope * CHIME_AMPLITUDE * Short.MAX_VALUE
                sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }
    }
}
