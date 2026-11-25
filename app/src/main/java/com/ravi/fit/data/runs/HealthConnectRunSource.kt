package com.ravi.fit.data.runs

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.ravi.fit.data.health.AndroidHealthConnectGateway
import com.ravi.fit.domain.aerobic.HeartRateSamplePoint
import com.ravi.fit.domain.aerobic.RawRunRecord
import com.ravi.fit.domain.aerobic.SpeedSamplePoint
import java.time.Instant
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException

/**
 * Data source boundary for reading raw running exercise sessions and telemetry from Health Connect.
 */
interface HealthConnectRunSource {
    /**
     * Reads all running sessions recorded between [startTimeMillis] and [endTimeMillis].
     *
     * @param startTimeMillis Inclusive lower epoch bound in milliseconds.
     * @param endTimeMillis Inclusive upper epoch bound in milliseconds.
     */
    suspend fun readRuns(startTimeMillis: Long, endTimeMillis: Long): List<RawRunRecord>
}

/**
 * Production [HealthConnectRunSource] querying [HealthConnectClient] for outdoor and treadmill runs.
 *
 * @property context Android [Context] used to verify Health Connect availability and obtain a client.
 */
class AndroidHealthConnectRunSource(
    private val context: Context,
) : HealthConnectRunSource {

    /**
     * Reads running [ExerciseSessionRecord] entries and their heart-rate, speed, and distance series
     * between [startTimeMillis] and [endTimeMillis], returning an empty list when SDK is unavailable.
     *
     * @param startTimeMillis Inclusive lower epoch bound in milliseconds.
     * @param endTimeMillis Inclusive upper epoch bound in milliseconds.
     */
    override suspend fun readRuns(startTimeMillis: Long, endTimeMillis: Long): List<RawRunRecord> {
        if (endTimeMillis <= startTimeMillis) {
            return emptyList()
        }
        val appContext = context.applicationContext ?: context
        val sdkStatus = HealthConnectClient.getSdkStatus(
            appContext,
            AndroidHealthConnectGateway.PROVIDER_PACKAGE_NAME,
        )
        if (sdkStatus != HealthConnectClient.SDK_AVAILABLE) {
            return emptyList()
        }
        val client = HealthConnectClient.getOrCreate(appContext)
        val sessions = readRunningSessions(
            client = client,
            startTime = Instant.ofEpochMilli(startTimeMillis),
            endTime = Instant.ofEpochMilli(endTimeMillis),
        )
        return sessions
            .map { session -> buildRawRunRecord(client = client, session = session) }
            .sortedByDescending { record -> record.startTimeEpochMillis }
    }

    /**
     * Queries all [ExerciseSessionRecord] items in `[startTime, endTime]` and keeps only running sessions.
     *
     * @param client Active [HealthConnectClient] used to read records.
     * @param startTime Inclusive start [Instant] of the query range.
     * @param endTime Inclusive end [Instant] of the query range.
     */
    private suspend fun readRunningSessions(
        client: HealthConnectClient,
        startTime: Instant,
        endTime: Instant,
    ): List<ExerciseSessionRecord> {
        val records = readAllRecords(
            client = client,
            recordType = ExerciseSessionRecord::class,
            timeRangeFilter = TimeRangeFilter.between(startTime, endTime),
        )
        return records.filter(::isRunningSession)
    }

    /**
     * Checks whether [session] represents an outdoor run or treadmill run.
     *
     * @param session Health Connect [ExerciseSessionRecord] to inspect.
     */
    private fun isRunningSession(session: ExerciseSessionRecord): Boolean {
        return session.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING ||
            session.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL
    }

    /**
     * Assembles a [RawRunRecord] for [session] by loading associated heart-rate, speed, and distance data.
     *
     * @param client Active [HealthConnectClient] used to query telemetry series.
     * @param session Running [ExerciseSessionRecord] supplying session ID, title, and timestamps.
     */
    private suspend fun buildRawRunRecord(
        client: HealthConnectClient,
        session: ExerciseSessionRecord,
    ): RawRunRecord {
        val startTime = session.startTime
        val endTime = session.endTime
        return RawRunRecord(
            sessionId = session.metadata.id,
            title = session.title?.trim()?.takeIf { title -> title.isNotEmpty() },
            startTimeEpochMillis = startTime.toEpochMilli(),
            endTimeEpochMillis = endTime.toEpochMilli(),
            distanceMeters = readTotalDistanceMeters(client, startTime, endTime),
            heartRateSamples = readHeartRateSamples(client, startTime, endTime),
            speedSamples = readSpeedSamples(client, startTime, endTime),
        )
    }

    /**
     * Reads chronologically sorted [HeartRateSamplePoint] entries within `[startTime, endTime]`.
     *
     * @param client Active [HealthConnectClient] used to read [HeartRateRecord] series.
     * @param startTime Inclusive session start [Instant].
     * @param endTime Inclusive session end [Instant].
     */
    private suspend fun readHeartRateSamples(
        client: HealthConnectClient,
        startTime: Instant,
        endTime: Instant,
    ): List<HeartRateSamplePoint> {
        val records = readOptionalSeriesRecords(
            client = client,
            recordType = HeartRateRecord::class,
            startTime = startTime,
            endTime = endTime,
        )
        return records
            .flatMap { record -> record.samples }
            .filter { sample -> isWithinWindow(sample.time, startTime, endTime) }
            .map { sample ->
                HeartRateSamplePoint(
                    timestampEpochMillis = sample.time.toEpochMilli(),
                    bpm = sample.beatsPerMinute.toInt(),
                )
            }
            .sortedBy { point -> point.timestampEpochMillis }
    }

    /**
     * Reads chronologically sorted [SpeedSamplePoint] entries within `[startTime, endTime]`.
     *
     * @param client Active [HealthConnectClient] used to read [SpeedRecord] series.
     * @param startTime Inclusive session start [Instant].
     * @param endTime Inclusive session end [Instant].
     */
    private suspend fun readSpeedSamples(
        client: HealthConnectClient,
        startTime: Instant,
        endTime: Instant,
    ): List<SpeedSamplePoint> {
        val records = readOptionalSeriesRecords(
            client = client,
            recordType = SpeedRecord::class,
            startTime = startTime,
            endTime = endTime,
        )
        return records
            .flatMap { record -> record.samples }
            .filter { sample -> isWithinWindow(sample.time, startTime, endTime) }
            .map { sample ->
                SpeedSamplePoint(
                    timestampEpochMillis = sample.time.toEpochMilli(),
                    metersPerSecond = sample.speed.inMetersPerSecond,
                )
            }
            .sortedBy { point -> point.timestampEpochMillis }
    }

    /**
     * Sums [DistanceRecord] meters recorded during `[startTime, endTime]`, or returns `null` if absent.
     *
     * @param client Active [HealthConnectClient] used to read [DistanceRecord] entries.
     * @param startTime Inclusive session start [Instant].
     * @param endTime Inclusive session end [Instant].
     */
    private suspend fun readTotalDistanceMeters(
        client: HealthConnectClient,
        startTime: Instant,
        endTime: Instant,
    ): Double? {
        val records = readOptionalSeriesRecords(
            client = client,
            recordType = DistanceRecord::class,
            startTime = startTime,
            endTime = endTime,
        )
        if (records.isEmpty()) {
            return null
        }
        return records.sumOf { record -> record.distance.inMeters }
    }

    /**
     * Reads telemetry [Record] items in `[startTime, endTime]`, returning empty when an individual
     * telemetry permission is revoked ([SecurityException]) so the run session itself still loads.
     *
     * @param client Active [HealthConnectClient] used to read records.
     * @param recordType Kotlin class token of the Health Connect [Record] subtype.
     * @param startTime Inclusive start [Instant] of the session window.
     * @param endTime Inclusive end [Instant] of the session window.
     */
    private suspend fun <T : Record> readOptionalSeriesRecords(
        client: HealthConnectClient,
        recordType: KClass<T>,
        startTime: Instant,
        endTime: Instant,
    ): List<T> {
        return try {
            readAllRecords(
                client = client,
                recordType = recordType,
                timeRangeFilter = TimeRangeFilter.between(startTime, endTime),
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: SecurityException) {
            emptyList()
        }
    }

    /**
     * Paginates through all matching [recordType] records for [timeRangeFilter] up to [MAX_PAGE_COUNT].
     *
     * @param client Active [HealthConnectClient] executing each page request.
     * @param recordType Kotlin class token of the Health Connect [Record] subtype.
     * @param timeRangeFilter Time window bounding the query.
     */
    private suspend fun <T : Record> readAllRecords(
        client: HealthConnectClient,
        recordType: KClass<T>,
        timeRangeFilter: TimeRangeFilter,
    ): List<T> {
        val collected = mutableListOf<T>()
        var pageToken: String? = null
        var pagesRead = 0
        do {
            val request = ReadRecordsRequest(
                recordType = recordType,
                timeRangeFilter = timeRangeFilter,
                dataOriginFilter = emptySet(),
                ascendingOrder = true,
                pageSize = DEFAULT_PAGE_SIZE,
                pageToken = pageToken,
            )
            val response = client.readRecords(request)
            collected.addAll(response.records)
            pageToken = response.pageToken
            pagesRead += 1
        } while (pageToken != null && pagesRead < MAX_PAGE_COUNT)
        return collected
    }

    /**
     * Returns `true` when [timestamp] falls inclusively between [startTime] and [endTime].
     *
     * @param timestamp Sample [Instant] to test.
     * @param startTime Inclusive window start [Instant].
     * @param endTime Inclusive window end [Instant].
     */
    private fun isWithinWindow(
        timestamp: Instant,
        startTime: Instant,
        endTime: Instant,
    ): Boolean {
        return !timestamp.isBefore(startTime) && !timestamp.isAfter(endTime)
    }

    /**
     * Pagination constants for Health Connect record queries.
     */
    companion object {
        /** Number of Health Connect records requested per IPC page. */
        private const val DEFAULT_PAGE_SIZE: Int = 1_000

        /** Upper safety bound on consecutive pages fetched for a single query. */
        private const val MAX_PAGE_COUNT: Int = 50
    }
}
