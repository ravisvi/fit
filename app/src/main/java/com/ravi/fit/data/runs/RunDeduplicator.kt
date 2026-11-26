package com.ravi.fit.data.runs

import com.ravi.fit.domain.aerobic.RawRunRecord

/**
 * Stateless multi-origin Health Connect run deduplicator and single-origin telemetry selector.
 *
 * Collapses overlapping duplicate sessions (such as simultaneous Fitbit Watch and Nike Run Club
 * recordings) into one canonical [RawRunRecord] without summing duplicate distances or interleaving
 * duplicate sample streams, while preserving all merged `aliasSessionIds` for annotation lookup.
 */
object RunDeduplicator {
    /** Authoritative Pixel Watch Fitbit mobile companion package name preferred during deduplication. */
    const val FITBIT_PACKAGE_NAME: String = "com.fitbit.FitbitMobile"

    /** Nike Run Club Android package name frequently recorded alongside Fitbit watch runs. */
    const val NRC_PACKAGE_NAME: String = "com.nike.plusgps"

    /** Minimum overlap fraction of the shorter session's duration required to merge two runs. */
    const val OVERLAP_RATIO_THRESHOLD: Double = 0.50

    /** Default per-record weight used when callers score origins by record count. */
    private const val DEFAULT_RECORD_WEIGHT: Int = 1

    /** Threshold below or at which a list or origin map needs no multi-item arbitration. */
    private const val SINGLE_ITEM_COUNT: Int = 1

    /** Zero-millisecond duration constant for instantaneous or non-overlapping boundary checks. */
    private const val ZERO_DURATION_MILLIS: Long = 0L

    /** Zero sample-count baseline used when checking whether a run carries sensor streams. */
    private const val ZERO_SAMPLE_COUNT: Int = 0

    /** Exclusive lower bound (`0.0`) confirming positive recorded distance telemetry. */
    private const val MIN_POSITIVE_DISTANCE_METERS: Double = 0.0

    /** Priority comparator ordering candidate cluster runs from strongest canonical choice to weakest. */
    private val canonicalPriorityComparator: Comparator<RawRunRecord> =
        compareByDescending<RawRunRecord> { record -> isFitbitWithTelemetry(record) }
            .thenByDescending { record -> countTelemetrySamples(record) }
            .thenByDescending { record -> hasPositiveDistance(record) }
            .thenByDescending { record -> record.distanceMeters != null }
            .thenByDescending { record -> computeDurationMillis(record) }
            .thenBy { record -> record.sessionId }

    /**
     * Deduplicates overlapping multi-origin [RawRunRecord] sessions into canonical runs sorted
     * descending by `startTimeEpochMillis`, backfilling missing optional fields and collecting
     * all distinct `aliasSessionIds` with `canonical.sessionId` first.
     *
     * @param runs Raw Health Connect run records potentially containing overlapping duplicates.
     */
    fun deduplicateRuns(runs: List<RawRunRecord>): List<RawRunRecord> {
        if (runs.isEmpty()) return emptyList()
        val orderedInput = runs.sortedWith(
            compareBy<RawRunRecord> { record -> record.startTimeEpochMillis }
                .thenBy { record -> record.endTimeEpochMillis }
                .thenBy { record -> record.sessionId },
        )
        return buildOverlapClusters(orderedInput)
            .map(::mergeCluster)
            .sortedWith(
                compareByDescending<RawRunRecord> { record -> record.startTimeEpochMillis }
                    .thenByDescending { record -> record.endTimeEpochMillis }
                    .thenBy { record -> record.sessionId },
            )
    }

    /**
     * Scopes [records] to a single `dataOrigin` package when multiple apps wrote telemetry to
     * Health Connect during the same session window, preventing double-counted distance or
     * elevation totals and interleaved duplicate sample series.
     *
     * @param records Telemetry records read from Health Connect for a session window.
     * @param preferredOriginPackage Optional package name of the parent `ExerciseSessionRecord`.
     * @param originSelector Extracts the origin package name from each record, if present.
     * @param weightSelector Assigns a richness weight to each record (defaults to `1` per record).
     */
    fun <T> selectSingleOriginRecords(
        records: List<T>,
        preferredOriginPackage: String?,
        originSelector: (T) -> String?,
        weightSelector: (T) -> Int = { DEFAULT_RECORD_WEIGHT },
    ): List<T> {
        if (records.size <= SINGLE_ITEM_COUNT) return records
        val groupedByOrigin = groupRecordsByOrigin(records, originSelector)
        if (groupedByOrigin.size <= SINGLE_ITEM_COUNT) return records
        val preferredKey = normalizePackageName(preferredOriginPackage)
        if (preferredKey != null) {
            groupedByOrigin[preferredKey]?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        groupedByOrigin[FITBIT_PACKAGE_NAME]?.takeIf { it.isNotEmpty() }?.let { return it }
        return selectHighestWeightOriginGroup(groupedByOrigin, weightSelector)
    }

    /**
     * Partitions [orderedRuns] into connected components where edges join runs overlapping by at
     * least [OVERLAP_RATIO_THRESHOLD] of the shorter session's duration (or sharing `sessionId`).
     *
     * @param orderedRuns Deterministically sorted raw run records to partition.
     */
    private fun buildOverlapClusters(orderedRuns: List<RawRunRecord>): List<List<RawRunRecord>> {
        val visited = BooleanArray(orderedRuns.size)
        val clusters = mutableListOf<List<RawRunRecord>>()
        for (startIndex in orderedRuns.indices) {
            if (!visited[startIndex]) {
                clusters.add(collectConnectedCluster(orderedRuns, startIndex, visited))
            }
        }
        return clusters
    }

    /**
     * Collects all runs transitively overlapping with `orderedRuns[seedIndex]` via breadth-first search.
     *
     * @param orderedRuns All candidate run records indexed consistently with [visited].
     * @param seedIndex Starting index of the unvisited cluster seed.
     * @param visited Mutable boolean flags tracking indices already assigned to a cluster.
     */
    private fun collectConnectedCluster(
        orderedRuns: List<RawRunRecord>,
        seedIndex: Int,
        visited: BooleanArray,
    ): List<RawRunRecord> {
        val queue = ArrayDeque<Int>()
        val cluster = mutableListOf<RawRunRecord>()
        visited[seedIndex] = true
        queue.addLast(seedIndex)
        while (queue.isNotEmpty()) {
            val current = orderedRuns[queue.removeFirst()]
            cluster.add(current)
            enqueueOverlappingNeighbors(orderedRuns, current, visited, queue)
        }
        return cluster
    }

    /**
     * Marks unvisited runs in [orderedRuns] that overlap with [current] and appends them to [queue].
     *
     * @param orderedRuns All candidate run records to test against [current].
     * @param current Active run record being expanded in the current cluster.
     * @param visited Mutable boolean flags tracking already-enqueued indices.
     * @param queue Pending BFS index queue for the active cluster.
     */
    private fun enqueueOverlappingNeighbors(
        orderedRuns: List<RawRunRecord>,
        current: RawRunRecord,
        visited: BooleanArray,
        queue: ArrayDeque<Int>,
    ) {
        for (candidateIndex in orderedRuns.indices) {
            if (!visited[candidateIndex] && shouldMergeRuns(current, orderedRuns[candidateIndex])) {
                visited[candidateIndex] = true
                queue.addLast(candidateIndex)
            }
        }
    }

    /**
     * Returns `true` when [first] and [second] share the same non-blank `sessionId` or overlap in
     * time by at least [OVERLAP_RATIO_THRESHOLD] of the shorter session's duration.
     *
     * @param first First run record under comparison.
     * @param second Second run record under comparison.
     */
    private fun shouldMergeRuns(first: RawRunRecord, second: RawRunRecord): Boolean {
        val firstId = first.sessionId.trim()
        val secondId = second.sessionId.trim()
        if (firstId.isNotEmpty() && firstId == secondId) return true
        return hasSufficientTimeOverlap(first, second)
    }

    /**
     * Evaluates whether [first] and [second] overlap by `>= 50%` of the shorter run's duration,
     * handling zero-duration exact-timestamp edge cases safely.
     *
     * @param first First run record supplying `[startTimeEpochMillis, endTimeEpochMillis]`.
     * @param second Second run record supplying `[startTimeEpochMillis, endTimeEpochMillis]`.
     */
    private fun hasSufficientTimeOverlap(first: RawRunRecord, second: RawRunRecord): Boolean {
        val startA = minOf(first.startTimeEpochMillis, first.endTimeEpochMillis)
        val endA = maxOf(first.startTimeEpochMillis, first.endTimeEpochMillis)
        val startB = minOf(second.startTimeEpochMillis, second.endTimeEpochMillis)
        val endB = maxOf(second.startTimeEpochMillis, second.endTimeEpochMillis)
        val durationA = endA - startA
        val durationB = endB - startB
        val shorterDuration = minOf(durationA, durationB)
        if (shorterDuration == ZERO_DURATION_MILLIS) {
            return hasZeroDurationOverlap(startA, durationA, startB, endB, durationB)
        }
        val overlapMillis = (minOf(endA, endB) - maxOf(startA, startB)).coerceAtLeast(ZERO_DURATION_MILLIS)
        if (overlapMillis == ZERO_DURATION_MILLIS) return false
        return overlapMillis.toDouble() / shorterDuration.toDouble() >= OVERLAP_RATIO_THRESHOLD
    }

    /**
     * Resolves overlap when at least one session has `0ms` duration: two zero-duration runs must
     * share an exact timestamp, while a zero-duration run overlaps a positive window when its
     * timestamp falls inclusively within `[otherStart, otherEnd]`.
     *
     * @param startA Normalized start epoch timestamp of the first run.
     * @param durationA Non-negative duration in milliseconds of the first run.
     * @param startB Normalized start epoch timestamp of the second run.
     * @param endB Normalized end epoch timestamp of the second run.
     * @param durationB Non-negative duration in milliseconds of the second run.
     */
    private fun hasZeroDurationOverlap(
        startA: Long,
        durationA: Long,
        startB: Long,
        endB: Long,
        durationB: Long,
    ): Boolean {
        if (durationA == ZERO_DURATION_MILLIS && durationB == ZERO_DURATION_MILLIS) {
            return startA == startB
        }
        if (durationA == ZERO_DURATION_MILLIS) {
            return startA in startB..endB
        }
        val endA = startA + durationA
        return startB in startA..endA
    }

    /**
     * Selects the canonical [RawRunRecord] from [cluster], backfills missing optional fields from
     * the highest-priority siblings, and populates `aliasSessionIds` with `canonical.sessionId` first.
     *
     * @param cluster Non-empty list of overlapping [RawRunRecord] entries representing one run.
     */
    private fun mergeCluster(cluster: List<RawRunRecord>): RawRunRecord {
        val ranked = cluster.sortedWith(canonicalPriorityComparator)
        val canonical = ranked.first()
        val aliasIds = collectAliasSessionIds(canonical = canonical, rankedCluster = ranked)
        if (ranked.size <= SINGLE_ITEM_COUNT) {
            return canonical.copy(aliasSessionIds = aliasIds)
        }
        val siblings = ranked.drop(SINGLE_ITEM_COUNT)
        return backfillFromSiblings(canonical = canonical, siblings = siblings, aliasIds = aliasIds)
    }

    /**
     * Fills only missing optional fields on [canonical] from [siblings] without summing distances
     * or concatenating duplicate sample streams across siblings.
     *
     * @param canonical Winning primary [RawRunRecord] selected for the cluster.
     * @param siblings Remaining cluster records ordered from strongest to weakest fallback candidate.
     * @param aliasIds Ordered distinct session and alias IDs across the entire cluster.
     */
    private fun backfillFromSiblings(
        canonical: RawRunRecord,
        siblings: List<RawRunRecord>,
        aliasIds: List<String>,
    ): RawRunRecord {
        val resolvedTitle = canonical.title?.takeIf(String::isNotBlank)
            ?: siblings.firstNotNullOfOrNull { sibling -> sibling.title?.takeIf(String::isNotBlank) }
        return canonical.copy(
            title = resolvedTitle,
            distanceMeters = canonical.distanceMeters
                ?: siblings.firstNotNullOfOrNull { sibling -> sibling.distanceMeters },
            elevationGainMeters = canonical.elevationGainMeters
                ?: siblings.firstNotNullOfOrNull { sibling -> sibling.elevationGainMeters },
            heartRateSamples = canonical.heartRateSamples.ifEmpty { selectBestSampleList(siblings) { it.heartRateSamples } },
            speedSamples = canonical.speedSamples.ifEmpty { selectBestSampleList(siblings) { it.speedSamples } },
            cadenceSamples = canonical.cadenceSamples.ifEmpty { selectBestSampleList(siblings) { it.cadenceSamples } },
            laps = canonical.laps.ifEmpty { siblings.firstOrNull { it.laps.isNotEmpty() }?.laps.orEmpty() },
            aliasSessionIds = aliasIds,
        )
    }

    /**
     * Picks the richest non-empty sample list extracted by [selector] across [siblings], preserving
     * [siblings] priority order on equal sample counts.
     *
     * @param siblings Candidate sibling records ordered by canonical priority.
     * @param selector Function extracting a sample list from a [RawRunRecord].
     */
    private fun <S> selectBestSampleList(
        siblings: List<RawRunRecord>,
        selector: (RawRunRecord) -> List<S>,
    ): List<S> {
        return siblings
            .map(selector)
            .filter { samples -> samples.isNotEmpty() }
            .maxByOrNull { samples -> samples.size }
            .orEmpty()
    }

    /**
     * Collects all distinct non-blank `sessionId` and `aliasSessionIds` values across [rankedCluster]
     * while guaranteeing `canonical.sessionId` appears first.
     *
     * @param canonical Winning canonical [RawRunRecord] whose `sessionId` anchors index `0`.
     * @param rankedCluster All records in the overlapping cluster in priority order.
     */
    private fun collectAliasSessionIds(
        canonical: RawRunRecord,
        rankedCluster: List<RawRunRecord>,
    ): List<String> {
        val orderedIds = LinkedHashSet<String>()
        canonical.sessionId.trim().takeIf(String::isNotEmpty)?.let(orderedIds::add)
        for (record in rankedCluster) {
            record.sessionId.trim().takeIf(String::isNotEmpty)?.let(orderedIds::add)
            for (aliasId in record.aliasSessionIds) {
                aliasId.trim().takeIf(String::isNotEmpty)?.let(orderedIds::add)
            }
        }
        return orderedIds.toList()
    }

    /**
     * Groups [records] by trimmed non-blank origin package name extracted via [originSelector].
     *
     * @param records Input telemetry records to bucket by source app package.
     * @param originSelector Function returning the raw package name for a record.
     */
    private fun <T> groupRecordsByOrigin(
        records: List<T>,
        originSelector: (T) -> String?,
    ): Map<String, List<T>> {
        val grouped = LinkedHashMap<String, MutableList<T>>()
        for (record in records) {
            val origin = normalizePackageName(originSelector(record)) ?: continue
            grouped.getOrPut(origin) { mutableListOf() }.add(record)
        }
        return grouped
    }

    /**
     * Selects the record list from [groupedByOrigin] with the highest total [weightSelector] sum,
     * breaking ties lexicographically by origin package name.
     *
     * @param groupedByOrigin Non-empty map of origin package names to their non-empty record lists.
     * @param weightSelector Function scoring each individual record's sample richness.
     */
    private fun <T> selectHighestWeightOriginGroup(
        groupedByOrigin: Map<String, List<T>>,
        weightSelector: (T) -> Int,
    ): List<T> {
        return groupedByOrigin.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<T>>> { entry ->
                    entry.value.sumOf(weightSelector)
                }.thenBy { entry -> entry.key },
            )
            .first()
            .value
    }

    /**
     * Returns `true` when [record] originates from [FITBIT_PACKAGE_NAME] and carries sensor or distance telemetry.
     *
     * @param record Candidate [RawRunRecord] to evaluate.
     */
    private fun isFitbitWithTelemetry(record: RawRunRecord): Boolean {
        return normalizePackageName(record.dataOriginPackage) == FITBIT_PACKAGE_NAME &&
            hasTelemetry(record)
    }

    /**
     * Returns `true` when [record] contains at least one HR/speed/cadence sample or positive distance.
     *
     * @param record Candidate [RawRunRecord] to inspect for recorded telemetry.
     */
    private fun hasTelemetry(record: RawRunRecord): Boolean {
        return countTelemetrySamples(record) > ZERO_SAMPLE_COUNT || hasPositiveDistance(record)
    }

    /**
     * Sums total heart-rate, speed, and cadence sample points attached to [record].
     *
     * @param record Candidate [RawRunRecord] whose sample streams are counted.
     */
    private fun countTelemetrySamples(record: RawRunRecord): Int {
        return record.heartRateSamples.size + record.speedSamples.size + record.cadenceSamples.size
    }

    /**
     * Returns `true` when [record] has a non-null `distanceMeters` strictly greater than `0.0`.
     *
     * @param record Candidate [RawRunRecord] whose distance is checked.
     */
    private fun hasPositiveDistance(record: RawRunRecord): Boolean {
        return (record.distanceMeters ?: MIN_POSITIVE_DISTANCE_METERS) > MIN_POSITIVE_DISTANCE_METERS
    }

    /**
     * Computes the non-negative session duration in milliseconds for [record].
     *
     * @param record Candidate [RawRunRecord] supplying start and end timestamps.
     */
    private fun computeDurationMillis(record: RawRunRecord): Long {
        return (record.endTimeEpochMillis - record.startTimeEpochMillis)
            .coerceAtLeast(ZERO_DURATION_MILLIS)
    }

    /**
     * Trims [rawPackageName] and returns `null` when null or blank.
     *
     * @param rawPackageName Raw Android application package identifier, if any.
     */
    private fun normalizePackageName(rawPackageName: String?): String? {
        return rawPackageName?.trim()?.takeIf(String::isNotEmpty)
    }
}
