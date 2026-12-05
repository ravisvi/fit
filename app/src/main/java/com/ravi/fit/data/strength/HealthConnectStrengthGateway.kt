package com.ravi.fit.data.strength

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.ravi.fit.data.health.AndroidHealthConnectGateway
import com.ravi.fit.domain.strength.LiveHeartRateSample
import com.ravi.fit.domain.strength.StrengthHeartRateProtocol
import java.time.Instant
import java.time.ZoneId
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException

/**
 * Boundary for writing completed strength & timed-circuit sessions to Android Health Connect
 * (`EXERCISE_TYPE_STRENGTH_TRAINING`) as the unified phone health source of truth.
 */
interface HealthConnectStrengthGateway {
    /**
     * Writes a completed strength workout session to Health Connect and returns the assigned
     * Health Connect record ID, or `null` when Health Connect or `WRITE_EXERCISE` is unavailable.
     *
     * @param clientRecordId Stable local workout `sessionId` preventing duplicate writes.
     * @param title Workout routine title.
     * @param startTimeEpochMillis Session start UTC epoch milliseconds.
     * @param endTimeEpochMillis Session completion UTC epoch milliseconds.
     * @param notes Concise workout summary attached to the Health Connect record.
     */
    suspend fun writeCompletedStrengthSession(
        clientRecordId: String,
        title: String,
        startTimeEpochMillis: Long,
        endTimeEpochMillis: Long,
        notes: String,
    ): String?

    /**
     * Deletes a previously written strength session and its paired heart-rate record from Health
     * Connect by [clientRecordId] when a reopened workout is discarded.
     *
     * @param clientRecordId Stable local workout `sessionId` used as the Health Connect client ID.
     */
    suspend fun deleteStrengthSession(clientRecordId: String) {}

    /**
     * Deletes only the Strength watch [HeartRateRecord] paired with [clientRecordId] when a
     * completed-then-reopened workout is discarded without a parent `healthConnectSessionId`.
     *
     * @param clientRecordId Stable local workout `sessionId` scoping the heart-rate client ID.
     */
    suspend fun deleteStrengthHeartRateSamples(clientRecordId: String) {}

    /**
     * Optionally writes watch-streamed Strength [samples] as a single Health Connect [HeartRateRecord]
     * when `WRITE_HEART_RATE` is granted, silently no-oping otherwise.
     *
     * @param clientRecordId Stable local workout `sessionId` scoping the heart-rate client record ID.
     * @param samples Ordered watch [LiveHeartRateSample] entries captured during the strength lift.
     */
    suspend fun writeStrengthHeartRateSamples(
        clientRecordId: String,
        samples: List<LiveHeartRateSample>,
    ) {}

    /**
     * Optionally writes watch-streamed Strength [samples] as a single Health Connect [HeartRateRecord]
     * while preserving any prior samples already recorded for [clientRecordId] since
     * [sessionStartEpochMillis].
     *
     * @param clientRecordId Stable local workout `sessionId` scoping the heart-rate client record ID.
     * @param samples Ordered watch [LiveHeartRateSample] entries captured during the strength lift.
     * @param sessionStartEpochMillis Original session start UTC epoch millis, or `null` to use lookback.
     */
    suspend fun writeStrengthHeartRateSamples(
        clientRecordId: String,
        samples: List<LiveHeartRateSample>,
        sessionStartEpochMillis: Long?,
    ) {
        writeStrengthHeartRateSamples(clientRecordId, samples)
    }
}

/**
 * Production [HealthConnectStrengthGateway] writing [ExerciseSessionRecord] entries via
 * [HealthConnectClient.insertRecords] without failing local saves if permission is revoked.
 *
 * @property context Android [Context] used to resolve Health Connect SDK status and client.
 * @property zoneId Local [ZoneId] providing start and end UTC offsets.
 * @property clientProvider Optional test hook overriding [HealthConnectClient] resolution.
 */
class AndroidHealthConnectStrengthGateway(
    private val context: Context,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
    private val clientProvider: (() -> HealthConnectClient?)? = null,
) : HealthConnectStrengthGateway {

    /**
     * Inserts or updates a single `EXERCISE_TYPE_STRENGTH_TRAINING` record in Health Connect when available.
     *
     * @param clientRecordId Stable local workout `sessionId`.
     * @param title Workout routine title.
     * @param startTimeEpochMillis Session start UTC epoch milliseconds.
     * @param endTimeEpochMillis Session completion UTC epoch milliseconds.
     * @param notes Concise workout summary text.
     */
    override suspend fun writeCompletedStrengthSession(
        clientRecordId: String,
        title: String,
        startTimeEpochMillis: Long,
        endTimeEpochMillis: Long,
        notes: String,
    ): String? {
        val client = resolveClientIfAvailable() ?: return null
        val safeEndMillis = maxOf(endTimeEpochMillis, startTimeEpochMillis + MIN_DURATION_MILLIS)
        val record = buildStrengthExerciseRecord(clientRecordId, title, startTimeEpochMillis, safeEndMillis, notes)
        return insertRecordSafely(client, record)
    }

    /**
     * Independently removes any Health Connect [ExerciseSessionRecord] (`clientRecordId`) and
     * paired [HeartRateRecord] (`"$clientRecordId:hr"`) without failing local session deletes.
     *
     * @param clientRecordId Stable local workout `sessionId` matching `Metadata.clientRecordId`.
     */
    override suspend fun deleteStrengthSession(clientRecordId: String) {
        val client = resolveClientIfAvailable() ?: return
        deleteRecordByClientIdSafely(client, ExerciseSessionRecord::class, clientRecordId)
        deleteRecordByClientIdSafely(client, HeartRateRecord::class, heartRateClientRecordId(clientRecordId))
    }

    /**
     * Removes only the Strength watch [HeartRateRecord] (`"$clientRecordId:hr"`) when Health
     * Connect is available, preserving local discard behavior on missing permissions or IPC errors.
     *
     * @param clientRecordId Stable local workout `sessionId` matching the session root ID.
     */
    override suspend fun deleteStrengthHeartRateSamples(clientRecordId: String) {
        val client = resolveClientIfAvailable() ?: return
        deleteRecordByClientIdSafely(client, HeartRateRecord::class, heartRateClientRecordId(clientRecordId))
    }

    /**
     * Writes Strength-only [samples] as a [HeartRateRecord] when Health Connect and optional
     * `WRITE_HEART_RATE` permission are available, merging any prior app-origin samples.
     *
     * @param clientRecordId Stable local workout `sessionId`.
     * @param samples Captured watch [LiveHeartRateSample] entries from the completed lift.
     */
    override suspend fun writeStrengthHeartRateSamples(
        clientRecordId: String,
        samples: List<LiveHeartRateSample>,
    ) {
        writeStrengthHeartRateSamples(
            clientRecordId = clientRecordId,
            samples = samples,
            sessionStartEpochMillis = null,
        )
    }

    /**
     * Best-effort reads any existing app-origin [HeartRateRecord] matching `"$clientRecordId:hr"`,
     * merges and deduplicates its samples with [samples], and upserts the combined record.
     *
     * @param clientRecordId Stable local workout `sessionId`.
     * @param samples Captured watch [LiveHeartRateSample] entries from the completed lift.
     * @param sessionStartEpochMillis Original session start UTC epoch millis, or `null` for lookback.
     */
    override suspend fun writeStrengthHeartRateSamples(
        clientRecordId: String,
        samples: List<LiveHeartRateSample>,
        sessionStartEpochMillis: Long?,
    ) {
        if (samples.isEmpty()) return
        val client = resolveClientIfAvailable() ?: return
        val existingRecords = readExistingHeartRateRecordsSafely(
            client = client,
            clientRecordId = clientRecordId,
            newSamples = samples,
            sessionStartEpochMillis = sessionStartEpochMillis,
        )
        val existingSamples = extractHeartRateSamples(existingRecords)
        val minVersion = existingRecords.maxOfOrNull { record ->
            record.metadata.clientRecordVersion + 1L
        } ?: 0L
        val mergedSamples = StrengthHeartRateProtocol.mergeSamples(
            existingSamples = existingSamples,
            newSamples = samples,
        )
        val record = buildStrengthHeartRateRecord(
            clientRecordId = clientRecordId,
            samples = mergedSamples,
            minClientRecordVersion = minVersion,
        ) ?: return
        insertHeartRateRecordSafely(client, record)
    }

    /**
     * Constructs a Health Connect [HeartRateRecord] from sorted, deduplicated watch [samples].
     *
     * @param clientRecordId Stable local workout `sessionId`.
     * @param samples Captured watch [LiveHeartRateSample] readings for the strength window.
     * @param minClientRecordVersion Minimum `clientRecordVersion` ensuring monotonic upserts.
     * @return Prepared [HeartRateRecord], or `null` when [samples] is empty.
     */
    internal fun buildStrengthHeartRateRecord(
        clientRecordId: String,
        samples: List<LiveHeartRateSample>,
        minClientRecordVersion: Long = 0L,
    ): HeartRateRecord? {
        val ordered = StrengthHeartRateProtocol.mergeSamples(
            existingSamples = emptyList(),
            newSamples = samples,
        )
        if (ordered.isEmpty()) return null
        val startMillis = ordered.first().recordedAtEpochMillis
        val endMillis = maxOf(ordered.last().recordedAtEpochMillis, startMillis + MIN_DURATION_MILLIS)
        val startInstant = Instant.ofEpochMilli(startMillis)
        val endInstant = Instant.ofEpochMilli(endMillis)
        return HeartRateRecord(
            startTime = startInstant,
            startZoneOffset = zoneId.rules.getOffset(startInstant),
            endTime = endInstant,
            endZoneOffset = zoneId.rules.getOffset(endInstant),
            samples = ordered.map { sample ->
                HeartRateRecord.Sample(
                    time = Instant.ofEpochMilli(sample.recordedAtEpochMillis),
                    beatsPerMinute = sample.bpm.toLong(),
                )
            },
            metadata = Metadata.activelyRecorded(
                device = Device(type = Device.TYPE_WATCH),
                clientRecordId = heartRateClientRecordId(clientRecordId),
                clientRecordVersion = maxOf(endMillis, minClientRecordVersion),
            ),
        )
    }

    /**
     * Constructs an [ExerciseSessionRecord] stamped with [Metadata.activelyRecorded] and a
     * monotonically increasing `clientRecordVersion` so re-finished sessions overwrite cleanly.
     *
     * @param clientRecordId Stable local workout `sessionId`.
     * @param title Workout routine title.
     * @param startMillis Session start UTC epoch milliseconds.
     * @param endMillis Clamped session end UTC epoch milliseconds (`> startMillis`).
     * @param notes Trimmed workout summary text.
     */
    internal fun buildStrengthExerciseRecord(
        clientRecordId: String,
        title: String,
        startMillis: Long,
        endMillis: Long,
        notes: String,
    ): ExerciseSessionRecord {
        val startInstant = Instant.ofEpochMilli(startMillis)
        val endInstant = Instant.ofEpochMilli(endMillis)
        return ExerciseSessionRecord(
            startTime = startInstant,
            startZoneOffset = zoneId.rules.getOffset(startInstant),
            endTime = endInstant,
            endZoneOffset = zoneId.rules.getOffset(endInstant),
            metadata = Metadata.activelyRecorded(
                device = Device(type = Device.TYPE_PHONE),
                clientRecordId = clientRecordId,
                clientRecordVersion = endMillis,
            ),
            exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
            title = title.trim().ifEmpty { DEFAULT_STRENGTH_TITLE },
            notes = notes.trim().takeIf(String::isNotEmpty),
        )
    }

    /**
     * Returns an active [HealthConnectClient] when Health Connect is installed and available.
     */
    private fun resolveClientIfAvailable(): HealthConnectClient? {
        if (clientProvider != null) {
            return clientProvider.invoke()
        }
        val appContext = context.applicationContext ?: context
        val sdkStatus = HealthConnectClient.getSdkStatus(
            appContext,
            AndroidHealthConnectGateway.PROVIDER_PACKAGE_NAME,
        )
        return if (sdkStatus == HealthConnectClient.SDK_AVAILABLE) {
            HealthConnectClient.getOrCreate(appContext)
        } else {
            null
        }
    }

    /**
     * Executes `insertRecords` while catching permission/IPC failures so local Room writes never fail.
     *
     * @param client Active [HealthConnectClient].
     * @param record Prepared [ExerciseSessionRecord] to insert.
     */
    private suspend fun insertRecordSafely(
        client: HealthConnectClient,
        record: ExerciseSessionRecord,
    ): String? {
        return try {
            client.insertRecords(listOf(record)).recordIdsList.firstOrNull()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Executes `insertRecords` for a [HeartRateRecord] while ignoring missing `WRITE_HEART_RATE`
     * or IPC errors so local strength saves never fail.
     *
     * @param client Active [HealthConnectClient].
     * @param record Merged [HeartRateRecord] to upsert.
     */
    private suspend fun insertHeartRateRecordSafely(
        client: HealthConnectClient,
        record: HeartRateRecord,
    ) {
        try {
            client.insertRecords(listOf(record))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Optional WRITE_HEART_RATE may be ungranted; never fail local strength completion.
        }
    }

    /**
     * Deletes records of [recordType] matching [targetClientRecordId] without blocking sibling
     * cleanups or local discards if permission is ungranted.
     *
     * @param client Active [HealthConnectClient].
     * @param recordType Health Connect [Record] class to delete.
     * @param targetClientRecordId Exact `Metadata.clientRecordId` value to delete.
     */
    private suspend fun <T : Record> deleteRecordByClientIdSafely(
        client: HealthConnectClient,
        recordType: KClass<T>,
        targetClientRecordId: String,
    ) {
        try {
            client.deleteRecords(
                recordType = recordType,
                recordIdsList = emptyList(),
                clientRecordIdsList = listOf(targetClientRecordId),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // Preserve local discard behavior even when Health Connect delete permission is revoked.
        }
    }

    /**
     * Best-effort reads any existing app-origin [HeartRateRecord] matching `"$clientRecordId:hr"`
     * so re-finishing a reopened workout preserves previously written samples.
     *
     * @param client Active [HealthConnectClient].
     * @param clientRecordId Stable local workout `sessionId`.
     * @param newSamples Newly captured watch [LiveHeartRateSample] entries.
     * @param sessionStartEpochMillis Original session start UTC epoch millis, or `null` for lookback.
     */
    private suspend fun readExistingHeartRateRecordsSafely(
        client: HealthConnectClient,
        clientRecordId: String,
        newSamples: List<LiveHeartRateSample>,
        sessionStartEpochMillis: Long?,
    ): List<HeartRateRecord> {
        val targetClientId = heartRateClientRecordId(clientRecordId)
        val appPackageName = (context.applicationContext ?: context).packageName
        val timeRange = buildHeartRateReadTimeRange(newSamples, sessionStartEpochMillis)
        return try {
            val collected = mutableListOf<HeartRateRecord>()
            var pageToken: String? = null
            var pagesRead = 0
            do {
                val request = ReadRecordsRequest(
                    recordType = HeartRateRecord::class,
                    timeRangeFilter = timeRange,
                    dataOriginFilter = setOf(DataOrigin(appPackageName)),
                    ascendingOrder = true,
                    pageSize = DEFAULT_READ_PAGE_SIZE,
                    pageToken = pageToken,
                )
                val response = client.readRecords(request)
                collected.addAll(
                    response.records.filter { record -> record.metadata.clientRecordId == targetClientId },
                )
                pageToken = response.pageToken
                pagesRead += 1
            } while (pageToken != null && pagesRead < MAX_READ_PAGES)
            collected
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Computes a padded [TimeRangeFilter] covering any prior [HeartRateRecord] from the session.
     *
     * @param newSamples Newly captured watch [LiveHeartRateSample] entries.
     * @param sessionStartEpochMillis Original session start UTC epoch millis, or `null` for lookback.
     */
    private fun buildHeartRateReadTimeRange(
        newSamples: List<LiveHeartRateSample>,
        sessionStartEpochMillis: Long?,
    ): TimeRangeFilter {
        val minNewMillis = newSamples.minOf(LiveHeartRateSample::recordedAtEpochMillis)
        val maxNewMillis = newSamples.maxOf(LiveHeartRateSample::recordedAtEpochMillis)
        val rangeStartMillis = if (sessionStartEpochMillis != null) {
            (minOf(sessionStartEpochMillis, minNewMillis) - READ_BOUNDARY_PADDING_MILLIS).coerceAtLeast(0L)
        } else {
            (minNewMillis - DEFAULT_HEART_RATE_LOOKBACK_MILLIS).coerceAtLeast(0L)
        }
        val rangeEndMillis = maxOf(maxNewMillis, sessionStartEpochMillis ?: maxNewMillis) +
            MIN_DURATION_MILLIS +
            READ_BOUNDARY_PADDING_MILLIS
        return TimeRangeFilter.between(
            Instant.ofEpochMilli(rangeStartMillis),
            Instant.ofEpochMilli(rangeEndMillis),
        )
    }

    /**
     * Converts Health Connect [HeartRateRecord.Sample] entries back into [LiveHeartRateSample]s.
     *
     * @param records Matching app-origin [HeartRateRecord] entries read from Health Connect.
     */
    private fun extractHeartRateSamples(records: List<HeartRateRecord>): List<LiveHeartRateSample> =
        records.flatMap { record ->
            record.samples.map { sample ->
                LiveHeartRateSample(
                    bpm = sample.beatsPerMinute.toInt(),
                    recordedAtEpochMillis = sample.time.toEpochMilli(),
                )
            }
        }

    /**
     * Returns the deterministic Health Connect `clientRecordId` used for a session's [HeartRateRecord].
     *
     * @param clientRecordId Stable local workout `sessionId`.
     */
    private fun heartRateClientRecordId(clientRecordId: String): String = "$clientRecordId$HR_RECORD_ID_SUFFIX"

    /**
     * Minimum session duration, lookback window, and fallback title constants for Health Connect.
     */
    companion object {
        private const val MIN_DURATION_MILLIS: Long = 1_000L
        private const val READ_BOUNDARY_PADDING_MILLIS: Long = 60_000L
        private const val DEFAULT_HEART_RATE_LOOKBACK_MILLIS: Long = 24L * 60L * 60L * 1_000L
        private const val DEFAULT_READ_PAGE_SIZE: Int = 100
        private const val MAX_READ_PAGES: Int = 10
        private const val DEFAULT_STRENGTH_TITLE: String = "Strength Training"
        private const val HR_RECORD_ID_SUFFIX: String = ":hr"
    }
}
