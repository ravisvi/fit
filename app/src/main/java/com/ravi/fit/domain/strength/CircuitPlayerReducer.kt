package com.ravi.fit.domain.strength

/**
 * Outcome emitted when advancing the guided circuit state machine by one second.
 *
 * @property state Updated [CircuitPlayerState] after the tick.
 * @property didTransitionPhase `true` when the phase timer reached `0` and transitioned to a new phase or completion.
 */
data class CircuitTickOutcome(
    val state: CircuitPlayerState,
    val didTransitionPhase: Boolean,
)

/**
 * Pure-Kotlin state machine driving the guided auto-advancing timed-circuit player across
 * `WORK -> TRANSITION -> WORK -> ... -> ROUND_REST -> Next Round -> COMPLETED`.
 */
object CircuitPlayerReducer {
    private const val FIRST_ROUND: Int = 1
    private const val FIRST_STATION_INDEX: Int = 0
    private const val MIN_ROUNDS: Int = 1
    private const val MIN_TIMER_SECONDS: Int = 1
    private const val ZERO_SECONDS: Int = 0
    private const val DEFAULT_WORK_SECONDS: Int = 45
    private const val STATION_STEP: Int = 1
    private const val ROUND_STEP: Int = 1

    private const val TRANSITION_LABEL: String = "Jump Rope / Transition"
    private const val ROUND_REST_LABEL: String = "Round Rest"
    private const val COMPLETED_LABEL: String = "Circuit Complete"

    /**
     * Initializes a running [CircuitPlayerState] at Round 1, Station 0 `WORK` for [session].
     *
     * @param session Active timed-circuit [ActiveWorkoutSession].
     */
    fun start(session: ActiveWorkoutSession): CircuitPlayerState {
        val groups = session.exerciseGroups
        if (!session.isTimedCircuit || groups.isEmpty()) return CircuitPlayerState()
        val totalRounds = session.roundsCount.coerceAtLeast(MIN_ROUNDS)
        val firstStationIndex = findFirstStationIndexInRound(groups, FIRST_ROUND) ?: return CircuitPlayerState()
        return buildWorkState(
            session = session,
            round = FIRST_ROUND,
            totalRounds = totalRounds,
            stationIndex = firstStationIndex,
            isPaused = false,
        )
    }

    /**
     * Toggles the paused flag on an active, incomplete [CircuitPlayerState].
     *
     * @param state Current [CircuitPlayerState].
     */
    fun togglePause(state: CircuitPlayerState): CircuitPlayerState {
        if (!state.isActive || state.phase == CircuitPhase.COMPLETED) return state
        return state.copy(isPaused = !state.isPaused)
    }

    /**
     * Adds [extraSeconds] to `remainingSeconds` on an active, incomplete [CircuitPlayerState].
     *
     * @param state Current [CircuitPlayerState].
     * @param extraSeconds Signed seconds increment (e.g., `15`).
     */
    fun addSeconds(
        state: CircuitPlayerState,
        extraSeconds: Int,
    ): CircuitPlayerState {
        if (!state.isActive || state.phase == CircuitPhase.COMPLETED) return state
        val updated = (state.remainingSeconds + extraSeconds).coerceAtLeast(MIN_TIMER_SECONDS)
        return state.copy(
            remainingSeconds = updated,
            totalSeconds = maxOf(state.totalSeconds, updated),
        )
    }

    /**
     * Resets the guided circuit player back to its idle default state.
     */
    fun stop(): CircuitPlayerState = CircuitPlayerState()

    /**
     * Advances an active unpaused [state] by one second, transitioning phases when `remainingSeconds`
     * reaches `0` and flagging [CircuitTickOutcome.didTransitionPhase] for haptic buzzes.
     *
     * @param state Current [CircuitPlayerState].
     * @param session Active timed-circuit [ActiveWorkoutSession] supplying stations and durations.
     */
    fun stepOneSecond(
        state: CircuitPlayerState,
        session: ActiveWorkoutSession,
    ): CircuitTickOutcome {
        if (!state.isActive || state.isPaused || state.phase == CircuitPhase.COMPLETED) {
            return CircuitTickOutcome(state = state, didTransitionPhase = false)
        }
        val nextRemaining = state.remainingSeconds - STATION_STEP
        if (nextRemaining > ZERO_SECONDS) {
            return CircuitTickOutcome(
                state = state.copy(remainingSeconds = nextRemaining),
                didTransitionPhase = false,
            )
        }
        return CircuitTickOutcome(
            state = advancePhase(state = state, session = session),
            didTransitionPhase = true,
        )
    }

    /**
     * Immediately transitions [state] to the next sequential phase (`WORK`, `TRANSITION`,
     * `ROUND_REST`, or `COMPLETED`) according to [session]'s stations and intervals.
     *
     * @param state Current [CircuitPlayerState].
     * @param session Active timed-circuit [ActiveWorkoutSession].
     */
    fun advancePhase(
        state: CircuitPlayerState,
        session: ActiveWorkoutSession,
    ): CircuitPlayerState {
        if (!state.isActive || state.phase == CircuitPhase.COMPLETED) return state
        val groups = session.exerciseGroups
        if (groups.isEmpty()) return buildCompletedState(state.totalRounds)

        return when (state.phase) {
            CircuitPhase.WORK -> advanceFromWork(state, session)
            CircuitPhase.TRANSITION -> advanceFromTransition(state, session)
            CircuitPhase.ROUND_REST -> advanceFromRoundRest(state, session)
            CircuitPhase.COMPLETED -> state
        }
    }

    /**
     * Transitions out of a `WORK` station into `TRANSITION`, the next `WORK` station, `ROUND_REST`,
     * next round `WORK`, or `COMPLETED`.
     *
     * @param state Current [CircuitPlayerState] in [CircuitPhase.WORK].
     * @param session Active timed-circuit [ActiveWorkoutSession].
     */
    private fun advanceFromWork(
        state: CircuitPlayerState,
        session: ActiveWorkoutSession,
    ): CircuitPlayerState {
        val groups = session.exerciseGroups
        val nextIndex = findNextStationIndexInRound(groups, state.currentStationIndex, state.currentRound)
        if (nextIndex != null) {
            return if (session.transitionSeconds > ZERO_SECONDS) {
                buildTransitionState(
                    session = session,
                    round = state.currentRound,
                    totalRounds = state.totalRounds,
                    stationIndex = state.currentStationIndex,
                    nextStationIndex = nextIndex,
                    isPaused = state.isPaused,
                )
            } else {
                buildWorkState(
                    session = session,
                    round = state.currentRound,
                    totalRounds = state.totalRounds,
                    stationIndex = nextIndex,
                    isPaused = state.isPaused,
                )
            }
        }
        return advanceAtEndOfRound(state, session)
    }

    /**
     * Transitions out of `TRANSITION` into the next station's `WORK` phase.
     *
     * @param state Current [CircuitPlayerState] in [CircuitPhase.TRANSITION].
     * @param session Active timed-circuit [ActiveWorkoutSession].
     */
    private fun advanceFromTransition(
        state: CircuitPlayerState,
        session: ActiveWorkoutSession,
    ): CircuitPlayerState {
        val nextIndex = findNextStationIndexInRound(
            groups = session.exerciseGroups,
            afterIndex = state.currentStationIndex,
            round = state.currentRound,
        )
        if (nextIndex != null) {
            return buildWorkState(
                session = session,
                round = state.currentRound,
                totalRounds = state.totalRounds,
                stationIndex = nextIndex,
                isPaused = state.isPaused,
            )
        }
        return advanceAtEndOfRound(state, session)
    }

    /**
     * Transitions out of `ROUND_REST` into the first active station `WORK` of the next active round.
     *
     * @param state Current [CircuitPlayerState] in [CircuitPhase.ROUND_REST].
     * @param session Active timed-circuit [ActiveWorkoutSession].
     */
    private fun advanceFromRoundRest(
        state: CircuitPlayerState,
        session: ActiveWorkoutSession,
    ): CircuitPlayerState {
        val nextRoundEntry = findNextActiveRound(
            groups = session.exerciseGroups,
            startRound = state.currentRound + ROUND_STEP,
            totalRounds = state.totalRounds,
        ) ?: return buildCompletedState(state.totalRounds)
        return buildWorkState(
            session = session,
            round = nextRoundEntry.first,
            totalRounds = state.totalRounds,
            stationIndex = nextRoundEntry.second,
            isPaused = state.isPaused,
        )
    }

    /**
     * Resolves end-of-round transitions: enters `ROUND_REST` when `restSeconds > 0` and more
     * rounds with active stations remain, jumps directly to next round's first station when
     * `restSeconds <= 0`, or completes.
     *
     * @param state Current [CircuitPlayerState] finishing the round's final station.
     * @param session Active timed-circuit [ActiveWorkoutSession].
     */
    private fun advanceAtEndOfRound(
        state: CircuitPlayerState,
        session: ActiveWorkoutSession,
    ): CircuitPlayerState {
        val nextRoundEntry = findNextActiveRound(
            groups = session.exerciseGroups,
            startRound = state.currentRound + ROUND_STEP,
            totalRounds = state.totalRounds,
        ) ?: return buildCompletedState(state.totalRounds)
        if (session.restSeconds > ZERO_SECONDS) {
            return buildRoundRestState(
                session = session,
                round = state.currentRound,
                totalRounds = state.totalRounds,
                nextStationIndex = nextRoundEntry.second,
                isPaused = state.isPaused,
            )
        }
        return buildWorkState(
            session = session,
            round = nextRoundEntry.first,
            totalRounds = state.totalRounds,
            stationIndex = nextRoundEntry.second,
            isPaused = state.isPaused,
        )
    }

    /**
     * Constructs a [CircuitPhase.WORK] state for [stationIndex] in [round].
     *
     * @param session Active timed-circuit [ActiveWorkoutSession].
     * @param round 1-based current round.
     * @param totalRounds Total rounds configured on the session.
     * @param stationIndex 0-based station index inside `session.exerciseGroups`.
     * @param isPaused Whether the paused flag should be preserved on the new state.
     */
    private fun buildWorkState(
        session: ActiveWorkoutSession,
        round: Int,
        totalRounds: Int,
        stationIndex: Int,
        isPaused: Boolean,
    ): CircuitPlayerState {
        val groups = session.exerciseGroups
        val workSec = resolveStationWorkSeconds(groups[stationIndex], round, session)
        val nextIndex = findNextStationIndexInRound(groups, stationIndex, round)
        val nextRoundEntry = if (nextIndex == null) {
            findNextActiveRound(groups, round + ROUND_STEP, totalRounds)
        } else {
            null
        }
        val nextName = when {
            nextIndex != null && session.transitionSeconds > ZERO_SECONDS ->
                "$TRANSITION_LABEL • ${groups[nextIndex].exerciseName}"
            nextIndex != null -> groups[nextIndex].exerciseName
            nextRoundEntry != null && session.restSeconds > ZERO_SECONDS -> ROUND_REST_LABEL
            nextRoundEntry != null -> groups[nextRoundEntry.second].exerciseName
            else -> null
        }
        return CircuitPlayerState(
            isActive = true,
            isPaused = isPaused,
            phase = CircuitPhase.WORK,
            currentRound = round,
            totalRounds = totalRounds,
            currentStationIndex = stationIndex,
            currentStationName = groups[stationIndex].exerciseName,
            nextStationName = nextName,
            remainingSeconds = workSec,
            totalSeconds = workSec,
        )
    }

    /**
     * Constructs a [CircuitPhase.TRANSITION] state between [stationIndex] and [nextStationIndex].
     *
     * @param session Active timed-circuit [ActiveWorkoutSession].
     * @param round 1-based current round.
     * @param totalRounds Total rounds configured on the session.
     * @param stationIndex 0-based index of the station just finished.
     * @param nextStationIndex 0-based index of the next active station in [round].
     * @param isPaused Whether the paused flag should be preserved on the new state.
     */
    private fun buildTransitionState(
        session: ActiveWorkoutSession,
        round: Int,
        totalRounds: Int,
        stationIndex: Int,
        nextStationIndex: Int,
        isPaused: Boolean,
    ): CircuitPlayerState {
        val transitionSec = session.transitionSeconds.coerceAtLeast(MIN_TIMER_SECONDS)
        val nextStation = session.exerciseGroups[nextStationIndex].exerciseName
        return CircuitPlayerState(
            isActive = true,
            isPaused = isPaused,
            phase = CircuitPhase.TRANSITION,
            currentRound = round,
            totalRounds = totalRounds,
            currentStationIndex = stationIndex,
            currentStationName = TRANSITION_LABEL,
            nextStationName = nextStation,
            remainingSeconds = transitionSec,
            totalSeconds = transitionSec,
        )
    }

    /**
     * Constructs a [CircuitPhase.ROUND_REST] state after finishing [round] of [totalRounds].
     *
     * @param session Active timed-circuit [ActiveWorkoutSession].
     * @param round 1-based completed round number.
     * @param totalRounds Total rounds configured on the session.
     * @param nextStationIndex 0-based index of the first active station in the upcoming round.
     * @param isPaused Whether the paused flag should be preserved on the new state.
     */
    private fun buildRoundRestState(
        session: ActiveWorkoutSession,
        round: Int,
        totalRounds: Int,
        nextStationIndex: Int,
        isPaused: Boolean,
    ): CircuitPlayerState {
        val restSec = session.restSeconds.coerceAtLeast(MIN_TIMER_SECONDS)
        val nextStationName = session.exerciseGroups[nextStationIndex].exerciseName
        return CircuitPlayerState(
            isActive = true,
            isPaused = isPaused,
            phase = CircuitPhase.ROUND_REST,
            currentRound = round,
            totalRounds = totalRounds,
            currentStationIndex = session.exerciseGroups.lastIndex.coerceAtLeast(FIRST_STATION_INDEX),
            currentStationName = ROUND_REST_LABEL,
            nextStationName = nextStationName,
            remainingSeconds = restSec,
            totalSeconds = restSec,
        )
    }

    /**
     * Returns `true` if [group] should be performed during 1-based [round]; legacy fixtures with
     * empty `sets` remain active on every round.
     *
     * @param group Station [ActiveExerciseGroup] to evaluate.
     * @param round 1-based circuit round number.
     */
    private fun isStationActiveInRound(
        group: ActiveExerciseGroup,
        round: Int,
    ): Boolean = group.sets.isEmpty() || group.sets.size >= round

    /**
     * Finds the first station index strictly after [afterIndex] that is active in [round], or `null`.
     *
     * @param groups Ordered station [ActiveExerciseGroup] list.
     * @param afterIndex Exclusive starting station index.
     * @param round 1-based circuit round number.
     */
    private fun findNextStationIndexInRound(
        groups: List<ActiveExerciseGroup>,
        afterIndex: Int,
        round: Int,
    ): Int? {
        for (idx in (afterIndex + STATION_STEP) until groups.size) {
            if (isStationActiveInRound(groups[idx], round)) return idx
        }
        return null
    }

    /**
     * Finds the first active station index in [round], or `null` if no stations remain active.
     *
     * @param groups Ordered station [ActiveExerciseGroup] list.
     * @param round 1-based circuit round number.
     */
    private fun findFirstStationIndexInRound(
        groups: List<ActiveExerciseGroup>,
        round: Int,
    ): Int? = findNextStationIndexInRound(groups, FIRST_STATION_INDEX - STATION_STEP, round)

    /**
     * Finds the next `(round, firstStationIndex)` pair in `startRound..totalRounds`, or `null`.
     *
     * @param groups Ordered station [ActiveExerciseGroup] list.
     * @param startRound Candidate next 1-based round number.
     * @param totalRounds Configured total circuit rounds.
     */
    private fun findNextActiveRound(
        groups: List<ActiveExerciseGroup>,
        startRound: Int,
        totalRounds: Int,
    ): Pair<Int, Int>? {
        for (candidateRound in startRound..totalRounds) {
            val firstIdx = findFirstStationIndexInRound(groups, candidateRound)
            if (firstIdx != null) return candidateRound to firstIdx
        }
        return null
    }

    /**
     * Resolves station-specific work duration for [round] from timed `group.sets` when populated,
     * falling back to session-wide [resolveWorkSeconds] for rep-based or empty sets.
     *
     * @param group Station [ActiveExerciseGroup].
     * @param round 1-based active circuit round.
     * @param session Active timed-circuit [ActiveWorkoutSession].
     */
    private fun resolveStationWorkSeconds(
        group: ActiveExerciseGroup,
        round: Int,
        session: ActiveWorkoutSession,
    ): Int {
        val roundSet = group.sets.getOrNull(round - FIRST_ROUND) ?: group.sets.firstOrNull()
        return roundSet
            ?.takeIf { set -> set.isTimedSet && set.repsOrSeconds > ZERO_SECONDS }
            ?.repsOrSeconds
            ?: resolveWorkSeconds(session)
    }

    /**
     * Constructs the terminal [CircuitPhase.COMPLETED] state after all [totalRounds] finish.
     *
     * @param totalRounds Total completed rounds.
     */
    private fun buildCompletedState(totalRounds: Int): CircuitPlayerState = CircuitPlayerState(
        isActive = true,
        isPaused = false,
        phase = CircuitPhase.COMPLETED,
        currentRound = totalRounds,
        totalRounds = totalRounds,
        currentStationIndex = FIRST_STATION_INDEX,
        currentStationName = COMPLETED_LABEL,
        nextStationName = null,
        remainingSeconds = ZERO_SECONDS,
        totalSeconds = ZERO_SECONDS,
    )

    /**
     * Resolves positive work interval duration from [session], falling back to `45s`.
     *
     * @param session Active timed-circuit [ActiveWorkoutSession].
     */
    private fun resolveWorkSeconds(session: ActiveWorkoutSession): Int =
        if (session.workSeconds > ZERO_SECONDS) session.workSeconds else DEFAULT_WORK_SECONDS
}
