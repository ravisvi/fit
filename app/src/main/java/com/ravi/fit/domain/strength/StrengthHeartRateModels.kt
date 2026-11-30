package com.ravi.fit.domain.strength

/**
 * Connection and freshness state of the strength-only live Heart Rate badge in
 * `ActiveWorkoutStickyTopBar`.
 */
enum class LiveHeartRateStatus {
    /** No active watch HR stream or no sample has arrived yet (badge stays hidden). */
    DISCONNECTED,

    /** Fresh BPM sample received within [StrengthHeartRateProtocol.STALE_THRESHOLD_MILLIS]. */
    LIVE,

    /** Last BPM sample is older than [StrengthHeartRateProtocol.STALE_THRESHOLD_MILLIS] (muted badge). */
    STALE,
}

/**
 * Single strength-workout heart-rate reading streamed from the Pixel Watch companion.
 *
 * @property bpm Measured heart rate in beats per minute (`30..240`).
 * @property recordedAtEpochMillis UTC epoch timestamp in milliseconds when the sample was recorded.
 */
data class LiveHeartRateSample(
    val bpm: Int,
    val recordedAtEpochMillis: Long,
)

/**
 * Immutable UI state describing live Heart Rate shown at the top of `ActiveStrengthScreen`.
 *
 * @property bpm Latest valid heart rate in beats per minute, or `null` when unavailable.
 * @property lastUpdatedEpochMillis UTC epoch timestamp of [bpm], or `null` when unavailable.
 * @property status Freshness state ([LiveHeartRateStatus]) governing badge visibility and emphasis.
 */
data class LiveStrengthHeartRateState(
    val bpm: Int? = null,
    val lastUpdatedEpochMillis: Long? = null,
    val status: LiveHeartRateStatus = LiveHeartRateStatus.DISCONNECTED,
) {
    /** Whether the sticky top bar should render a visible HR pill (`LIVE` or `STALE` with valid BPM). */
    val shouldShowBadge: Boolean
        get() = bpm != null && status != LiveHeartRateStatus.DISCONNECTED
}

/**
 * Shared Wearable Data Layer paths, lease timing constants, and UTF-8 payload codec between
 * `:app` and `:wear` for Strength-only live Heart Rate streaming.
 */
object StrengthHeartRateProtocol {
    /** Phone -> watch path initiating an active strength HR streaming lease. */
    const val PATH_HR_START: String = "/simplyfit/strength/hr_start"

    /** Phone -> watch path renewing the active strength HR lease before the watch 45s watchdog expires. */
    const val PATH_HR_LEASE: String = "/simplyfit/strength/hr_lease"

    /** Phone -> watch path immediately stopping watch optical HR on Finish or Discard. */
    const val PATH_HR_STOP: String = "/simplyfit/strength/hr_stop"

    /** Watch -> phone path delivering `<bpm>:<epochMillis>` UTF-8 sample payloads. */
    const val PATH_HR_SAMPLE: String = "/simplyfit/strength/hr_sample"

    /** Periodic phone -> watch lease renewal cadence (`15s`, safely under watch `45s` watchdog). */
    const val LEASE_HEARTBEAT_INTERVAL_MILLIS: Long = 15_000L

    /** Age threshold (`15s`) after which a displayed BPM transitions from `LIVE` to `STALE`. */
    const val STALE_THRESHOLD_MILLIS: Long = 15_000L

    /** Maximum number of buffered strength HR samples retained per workout session (`2h @ 1 Hz`). */
    const val MAX_SESSION_SAMPLES: Int = 7_200

    /** Minimum physiologically valid BPM accepted from the watch stream. */
    private const val MIN_VALID_BPM: Int = 30

    /** Maximum physiologically valid BPM accepted from the watch stream. */
    private const val MAX_VALID_BPM: Int = 240

    /** Delimiter separating BPM and UTC epoch millis in the UTF-8 Wearable payload. */
    private const val PAYLOAD_DELIMITER: Char = ':'

    /**
     * Encodes [sample] into a compact `<bpm>:<epochMillis>` UTF-8 byte array.
     *
     * @param sample Valid [LiveHeartRateSample] to serialize.
     */
    fun encodeSample(sample: LiveHeartRateSample): ByteArray =
        "${sample.bpm}$PAYLOAD_DELIMITER${sample.recordedAtEpochMillis}".encodeToByteArray()

    /**
     * Decodes a `<bpm>:<epochMillis>` UTF-8 byte array into a validated [LiveHeartRateSample],
     * returning `null` for malformed payloads or out-of-range BPM readings.
     *
     * @param payload Raw Wearable message payload bytes.
     * @param fallbackEpochMillis Fallback timestamp when payload omits or zeros the epoch field.
     */
    fun decodeSample(
        payload: ByteArray,
        fallbackEpochMillis: Long = System.currentTimeMillis(),
    ): LiveHeartRateSample? {
        val raw = payload.decodeToString().trim()
        if (raw.isEmpty()) return null
        val parts = raw.split(PAYLOAD_DELIMITER)
        val bpm = parts.firstOrNull()?.toIntOrNull() ?: return null
        if (bpm !in MIN_VALID_BPM..MAX_VALID_BPM) return null
        val parsedEpoch = parts.getOrNull(1)?.toLongOrNull()
        val timestamp = if (parsedEpoch != null && parsedEpoch > 0L) parsedEpoch else fallbackEpochMillis
        return LiveHeartRateSample(bpm = bpm, recordedAtEpochMillis = timestamp)
    }

    /**
     * Merges [existingSamples] and [newSamples] in ascending timestamp order, deduplicating by
     * `recordedAtEpochMillis` (preferring [newSamples] on collision) and capping at [maxSamples].
     *
     * @param existingSamples Prior captured or persisted [LiveHeartRateSample] entries.
     * @param newSamples Newly streamed [LiveHeartRateSample] entries to merge on top.
     * @param maxSamples Maximum number of chronological samples to retain.
     */
    fun mergeSamples(
        existingSamples: List<LiveHeartRateSample>,
        newSamples: List<LiveHeartRateSample>,
        maxSamples: Int = MAX_SESSION_SAMPLES,
    ): List<LiveHeartRateSample> {
        if (existingSamples.isEmpty() && newSamples.isEmpty()) return emptyList()
        val byTimestamp = LinkedHashMap<Long, LiveHeartRateSample>(existingSamples.size + newSamples.size)
        existingSamples.forEach { sample -> byTimestamp[sample.recordedAtEpochMillis] = sample }
        newSamples.forEach { sample -> byTimestamp[sample.recordedAtEpochMillis] = sample }
        val sorted = byTimestamp.values.sortedBy(LiveHeartRateSample::recordedAtEpochMillis)
        return if (sorted.size > maxSamples) sorted.takeLast(maxSamples) else sorted
    }
}
