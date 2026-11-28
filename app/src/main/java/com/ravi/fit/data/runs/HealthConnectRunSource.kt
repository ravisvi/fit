package com.ravi.fit.data.runs

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseLap
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.ravi.fit.data.health.AndroidHealthConnectGateway
import com.ravi.fit.domain.aerobic.CadenceSamplePoint
import com.ravi.fit.domain.aerobic.HeartRateSamplePoint
import com.ravi.fit.domain.aerobic.LapInterval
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
     * Reads running [ExerciseSessionRecord] entries and their single-origin heart-rate, speed,
     * cadence, distance, elevation, and lap telemetry between [startTimeMillis] and
     * [endTimeMillis], deduplicating overlapping multi-origin sessions before returning.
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
        ensureSdkAvailable(sdkStatus)
        val client = HealthConnectClient.getOrCreate(appContext)
        val sessions = readRunningSessions(
            client = client,
            startTime = Instant.ofEpochMilli(startTimeMillis),
            endTime = Instant.ofEpochMilli(endTimeMillis),
        )
        val rawRecords = sessions.map { session ->
            buildRawRunRecord(client = client, session = session)
        }
        return RunDeduplicator.deduplicateRuns(rawRecords)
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
     * Assembles a [RawRunRecord] for [session] by loading single-origin heart-rate, speed,
     * cadence, distance, elevation, and device-marked lap intervals.
     *
     * @param client Active [HealthConnectClient] used to query telemetry series.
     * @param session Running [ExerciseSessionRecord] supplying session ID, origin, laps, and timestamps.
     */
    private suspend fun buildRawRunRecord(
        client: HealthConnectClient,
        session: ExerciseSessionRecord,
    ): RawRunRecord {
        val startTime = session.startTime
        val endTime = session.endTime
        val originPackage = extractOriginPackage(session)
        return RawRunRecord(
            sessionId = session.metadata.id,
            title = session.title?.trim()?.takeIf { title -> title.isNotEmpty() },
            startTimeEpochMillis = startTime.toEpochMilli(),
            endTimeEpochMillis = endTime.toEpochMilli(),
            distanceMeters = readTotalDistanceMeters(client, startTime, endTime, originPackage),
            heartRateSamples = readHeartRateSamples(client, startTime, endTime, originPackage),
            speedSamples = readSpeedSamples(client, startTime, endTime, originPackage),
            dataOriginPackage = originPackage,
            cadenceSamples = readCadenceSamples(client, startTime, endTime, originPackage),
            elevationGainMeters = readElevationGainMeters(client, startTime, endTime, originPackage),
            laps = mapSessionLaps(session.laps),
        )
    }

    /**
     * Maps Health Connect [ExerciseLap] entries to chronologically sorted [LapInterval] models.
     *
     * @param laps Device-recorded [ExerciseLap] list attached to the exercise session.
     */
    private fun mapSessionLaps(laps: List<ExerciseLap>): List<LapInterval> {
        return laps
            .map { lap ->
                LapInterval(
                    startTimeEpochMillis = lap.startTime.toEpochMilli(),
                    endTimeEpochMillis = lap.endTime.toEpochMilli(),
                    lengthMeters = lap.length?.inMeters,
                )
            }
            .sortedBy { interval -> interval.startTimeEpochMillis }
    }

    /**
     * Reads chronologically sorted single-origin [HeartRateSamplePoint] entries within `[startTime, endTime]`.
     *
     * @param client Active [HealthConnectClient] used to read [HeartRateRecord] series.
     * @param startTime Inclusive session start [Instant].
     * @param endTime Inclusive session end [Instant].
     * @param originPackage Optional package name of the parent session preferred during origin arbitration.
     */
    private suspend fun readHeartRateSamples(
        client: HealthConnectClient,
        startTime: Instant,
        endTime: Instant,
        originPackage: String?,
    ): List<HeartRateSamplePoint> {
        val records = readOptionalSeriesRecords(
            client = client,
            recordType = HeartRateRecord::class,
            startTime = startTime,
            endTime = endTime,
        )
        val scopedRecords = RunDeduplicator.selectSingleOriginRecords(
            records = records,
            preferredOriginPackage = originPackage,
            originSelector = ::extractOriginPackage,
            weightSelector = { record -> record.samples.size },
        )
        return scopedRecords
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
     * Reads chronologically sorted single-origin [SpeedSamplePoint] entries within `[startTime, endTime]`.
     *
     * @param client Active [HealthConnectClient] used to read [SpeedRecord] series.
     * @param startTime Inclusive session start [Instant].
     * @param endTime Inclusive session end [Instant].
     * @param originPackage Optional package name of the parent session preferred during origin arbitration.
     */
    private suspend fun readSpeedSamples(
        client: HealthConnectClient,
        startTime: Instant,
        endTime: Instant,
        originPackage: String?,
    ): List<SpeedSamplePoint> {
        val records = readOptionalSeriesRecords(
            client = client,
            recordType = SpeedRecord::class,
            startTime = startTime,
            endTime = endTime,
        )
        val scopedRecords = RunDeduplicator.selectSingleOriginRecords(
            records = records,
            preferredOriginPackage = originPackage,
            originSelector = ::extractOriginPackage,
            weightSelector = { record -> record.samples.size },
        )
        return scopedRecords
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
     * Reads chronologically sorted single-origin [CadenceSamplePoint] entries (`StepsCadenceRecord`)
     * within `[startTime, endTime]`.
     *
     * @param client Active [HealthConnectClient] used to read [StepsCadenceRecord] series.
     * @param startTime Inclusive session start [Instant].
     * @param endTime Inclusive session end [Instant].
     * @param originPackage Optional package name of the parent session preferred during origin arbitration.
     */
    private suspend fun readCadenceSamples(
        client: HealthConnectClient,
        startTime: Instant,
        endTime: Instant,
        originPackage: String?,
    ): List<CadenceSamplePoint> {
        val records = readOptionalSeriesRecords(
            client = client,
            recordType = StepsCadenceRecord::class,
            startTime = startTime,
            endTime = endTime,
        )
        val scopedRecords = RunDeduplicator.selectSingleOriginRecords(
            records = records,
            preferredOriginPackage = originPackage,
            originSelector = ::extractOriginPackage,
            weightSelector = { record -> record.samples.size },
        )
        return scopedRecords
            .flatMap { record -> record.samples }
            .filter { sample -> isWithinWindow(sample.time, startTime, endTime) }
            .map { sample ->
                CadenceSamplePoint(
                    timestampEpochMillis = sample.time.toEpochMilli(),
                    stepsPerMinute = sample.rate,
                )
            }
            .sortedBy { point -> point.timestampEpochMillis }
    }

    /**
     * Sums single-origin [DistanceRecord] meters recorded during `[startTime, endTime]`, or returns
     * `null` when absent.
     *
     * @param client Active [HealthConnectClient] used to read [DistanceRecord] entries.
     * @param startTime Inclusive session start [Instant].
     * @param endTime Inclusive session end [Instant].
     * @param originPackage Optional package name of the parent session preferred during origin arbitration.
     */
    private suspend fun readTotalDistanceMeters(
        client: HealthConnectClient,
        startTime: Instant,
        endTime: Instant,
        originPackage: String?,
    ): Double? {
        val records = readOptionalSeriesRecords(
            client = client,
            recordType = DistanceRecord::class,
            startTime = startTime,
            endTime = endTime,
        )
        val scopedRecords = RunDeduplicator.selectSingleOriginRecords(
            records = records,
            preferredOriginPackage = originPackage,
            originSelector = ::extractOriginPackage,
            weightSelector = { SINGLE_RECORD_WEIGHT },
        )
        if (scopedRecords.isEmpty()) {
            return null
        }
        return scopedRecords.sumOf { record -> record.distance.inMeters }
    }

    /**
     * Sums single-origin [ElevationGainedRecord] meters recorded during `[startTime, endTime]`, or
     * returns `null` when absent.
     *
     * @param client Active [HealthConnectClient] used to read [ElevationGainedRecord] entries.
     * @param startTime Inclusive session start [Instant].
     * @param endTime Inclusive session end [Instant].
     * @param originPackage Optional package name of the parent session preferred during origin arbitration.
     */
    private suspend fun readElevationGainMeters(
        client: HealthConnectClient,
        startTime: Instant,
        endTime: Instant,
        originPackage: String?,
    ): Double? {
        val records = readOptionalSeriesRecords(
            client = client,
            recordType = ElevationGainedRecord::class,
            startTime = startTime,
            endTime = endTime,
        )
        val scopedRecords = RunDeduplicator.selectSingleOriginRecords(
            records = records,
            preferredOriginPackage = originPackage,
            originSelector = ::extractOriginPackage,
            weightSelector = { SINGLE_RECORD_WEIGHT },
        )
        if (scopedRecords.isEmpty()) {
            return null
        }
        return scopedRecords.sumOf { record -> record.elevation.inMeters }
    }

    /**
     * Extracts the trimmed non-blank `dataOrigin.packageName` from [record], or returns `null`.
     *
     * @param record Health Connect [Record] whose `metadata.dataOrigin` is inspected.
     */
    private fun extractOriginPackage(record: Record): String? {
        return record.metadata.dataOrigin.packageName.trim().takeIf { it.isNotEmpty() }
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
        var pagesRead = INITIAL_PAGE_COUNT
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
            pagesRead += PAGE_INCREMENT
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
     * Pagination and record-scoring constants for Health Connect record queries.
     */
    companion object {
        /** Number of Health Connect records requested per IPC page. */
        private const val DEFAULT_PAGE_SIZE: Int = 1_000

        /** Upper safety bound on consecutive pages fetched for a single query. */
        private const val MAX_PAGE_COUNT: Int = 50

        /** Starting page counter before the first Health Connect page request executes. */
        private const val INITIAL_PAGE_COUNT: Int = 0

        /** Page counter increment applied after each Health Connect page read. */
        private const val PAGE_INCREMENT: Int = 1

        /** Unit weight assigned to non-series cumulative records (`DistanceRecord`, `ElevationGainedRecord`). */
        private const val SINGLE_RECORD_WEIGHT: Int = 1

        /** Error message thrown when [HealthConnectClient.getSdkStatus] reports Health Connect unavailable. */
        internal const val UNAVAILABLE_SDK_MESSAGE: String = "Health Connect is unavailable on this device."

        /**
         * Verifies [sdkStatus] equals [HealthConnectClient.SDK_AVAILABLE], throwing [IllegalStateException]
         * otherwise so repository callers preserve cached runs and surface a clear sync error.
         *
         * @param sdkStatus Integer status code returned by [HealthConnectClient.getSdkStatus].
         */
        internal fun ensureSdkAvailable(sdkStatus: Int) {
            if (sdkStatus != HealthConnectClient.SDK_AVAILABLE) {
                throw IllegalStateException(UNAVAILABLE_SDK_MESSAGE)
            }
        }
    }
}
