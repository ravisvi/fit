package com.ravi.fit.data.strength

import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.domain.strength.ExerciseDefinition
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.domain.strength.TemplateExerciseSlot
import com.ravi.fit.domain.strength.WorkoutTemplate
import org.json.JSONArray
import org.json.JSONObject

/**
 * Grouped exercise substitution candidates returned for `⇄ Swap` in Beginner and Advanced modes.
 *
 * @property curatedSubstitutes Primary same-pattern and curated primary-muscle equivalents shown in all modes.
 * @property extendedSubstitutes Broader cross-pattern muscle-group substitutes unlocked in [GymExperienceMode.ADVANCED].
 */
data class SwapSubstituteOptions(
    val curatedSubstitutes: List<ExerciseDefinition>,
    val extendedSubstitutes: List<ExerciseDefinition>,
)

/**
 * Pre-seeded Movement-Pattern Exercise Library, the 4 personal strength & timed-circuit templates
 * defined in `docs/PRD.md`, and deterministic `org.json` slot serialization helpers.
 */
object StrengthSeedCatalog {
    /** Stable template identifier for the Heavy Benchpress routine. */
    const val TEMPLATE_HEAVY_BENCH: String = "heavy_bench"

    /** Stable template identifier for the Heavy Squat routine. */
    const val TEMPLATE_HEAVY_SQUAT: String = "heavy_squat"

    /** Stable template identifier for the Heavy Deadlift routine. */
    const val TEMPLATE_HEAVY_DEADLIFT: String = "heavy_deadlift"

    /** Stable template identifier for the Home Full Body Timed Circuit routine. */
    const val TEMPLATE_HOME_CIRCUIT: String = "home_full_body_circuit"

    private const val ZERO_WEIGHT_LBS: Double = 0.0
    private const val BENCH_DEFAULT_WEIGHT_LBS: Double = 135.0
    private const val RDL_DEFAULT_WEIGHT_LBS: Double = 135.0
    private const val FACE_PULL_DEFAULT_WEIGHT_LBS: Double = 35.0
    private const val SQUAT_DEFAULT_WEIGHT_LBS: Double = 165.0
    private const val SPLIT_SQUAT_DEFAULT_WEIGHT_LBS: Double = 35.0
    private const val DEADLIFT_DEFAULT_WEIGHT_LBS: Double = 185.0
    private const val OHP_DEFAULT_WEIGHT_LBS: Double = 85.0
    private const val CABLE_ROW_DEFAULT_WEIGHT_LBS: Double = 100.0
    private const val FARMERS_CARRY_DEFAULT_WEIGHT_LBS: Double = 50.0
    private const val GOBLET_SQUAT_CIRCUIT_WEIGHT_LBS: Double = 35.0
    private const val NEUTRAL_DB_PRESS_CIRCUIT_WEIGHT_LBS: Double = 25.0
    private const val KICKSTAND_RDL_CIRCUIT_WEIGHT_LBS: Double = 35.0
    private const val FLOOR_PRESS_CIRCUIT_WEIGHT_LBS: Double = 30.0

    private const val PRIMARY_COMPOUND_SETS: Int = 4
    private const val ACCESSORY_SETS: Int = 3
    private const val CORE_FINISHER_SETS: Int = 2

    private const val FIVE_REPS: Int = 5
    private const val SIX_REPS: Int = 6
    private const val EIGHT_REPS: Int = 8
    private const val TEN_REPS: Int = 10
    private const val FIFTEEN_REPS: Int = 15

    private const val HOLD_OR_CARRY_SECONDS: Int = 45
    private const val CORE_FINISHER_SECONDS: Int = 20
    private const val NO_CIRCUIT_INTERVAL_SECONDS: Int = 0
    private const val BENCH_REST_SECONDS: Int = 120
    private const val HEAVY_LOWER_REST_SECONDS: Int = 150
    private const val STRAIGHT_SET_ROUNDS: Int = 1

    private const val CIRCUIT_WORK_SECONDS: Int = 45
    private const val CIRCUIT_TRANSITION_SECONDS: Int = 30
    private const val CIRCUIT_REST_SECONDS: Int = 90
    private const val CIRCUIT_ROUNDS: Int = 3
    private const val MIN_DECODED_POSITIVE: Int = 1
    private const val SAME_PATTERN_EXTENDED_PRIORITY: Int = 0
    private const val RELATED_PATTERN_EXTENDED_PRIORITY: Int = 1

    private const val KEY_EXERCISE_ID: String = "exerciseId"
    private const val KEY_EXERCISE_NAME: String = "exerciseName"
    private const val KEY_MOVEMENT_PATTERN: String = "movementPattern"
    private const val KEY_TARGET_SETS: String = "targetSets"
    private const val KEY_TARGET_REPS_OR_SECONDS: String = "targetRepsOrSeconds"
    private const val KEY_DEFAULT_WEIGHT_LBS: String = "defaultWeightLbs"
    private const val KEY_IS_TIMED: String = "isTimed"
    private const val KEY_INCLUDE_WARMUP_SET: String = "includeWarmupSet"
    private const val KEY_INCLUDE_TOP_SET: String = "includeTopSet"

    private val BARBELL_BENCH_PRESS = ExerciseDefinition(
        exerciseId = "barbell_bench_press",
        name = "Barbell Bench Press",
        movementPattern = MovementPattern.HORIZONTAL_PUSH,
    )
    private val DUMBBELL_FLOOR_PRESS = ExerciseDefinition(
        exerciseId = "dumbbell_floor_press",
        name = "Dumbbell Floor Press",
        movementPattern = MovementPattern.HORIZONTAL_PUSH,
    )
    private val INCLINE_DB_BENCH_PRESS = ExerciseDefinition(
        exerciseId = "incline_dumbbell_bench_press",
        name = "Incline Dumbbell Bench Press",
        movementPattern = MovementPattern.HORIZONTAL_PUSH,
    )
    private val WEIGHTED_PUSH_UPS = ExerciseDefinition(
        exerciseId = "weighted_push_ups",
        name = "Weighted Push-ups",
        movementPattern = MovementPattern.HORIZONTAL_PUSH,
    )
    private val CLOSE_GRIP_BENCH_PRESS = ExerciseDefinition(
        exerciseId = "close_grip_bench_press",
        name = "Close-Grip Bench Press",
        movementPattern = MovementPattern.HORIZONTAL_PUSH,
    )

    private val OVERHEAD_BARBELL_PRESS = ExerciseDefinition(
        exerciseId = "overhead_barbell_press",
        name = "Overhead Barbell Press",
        movementPattern = MovementPattern.VERTICAL_PUSH,
    )
    private val NEUTRAL_GRIP_DB_PRESS = ExerciseDefinition(
        exerciseId = "neutral_grip_db_press",
        name = "Neutral Grip DB Press",
        movementPattern = MovementPattern.VERTICAL_PUSH,
    )
    private val WEIGHTED_BODYWEIGHT_DIPS = ExerciseDefinition(
        exerciseId = "weighted_bodyweight_dips",
        name = "Weighted / Bodyweight Dips",
        movementPattern = MovementPattern.VERTICAL_PUSH,
    )
    private val SEATED_DB_SHOULDER_PRESS = ExerciseDefinition(
        exerciseId = "seated_db_shoulder_press",
        name = "Seated DB Shoulder Press",
        movementPattern = MovementPattern.VERTICAL_PUSH,
    )
    private val CABLE_TRICEPS_EXTENSION = ExerciseDefinition(
        exerciseId = "cable_triceps_extension",
        name = "Cable Triceps Extension",
        movementPattern = MovementPattern.VERTICAL_PUSH,
    )
    private val DUMBBELL_TRICEPS_EXTENSION = ExerciseDefinition(
        exerciseId = "dumbbell_triceps_extension",
        name = "Dumbbell Triceps Extension",
        movementPattern = MovementPattern.VERTICAL_PUSH,
    )
    private val TRICEPS_ROPE_PUSHDOWN = ExerciseDefinition(
        exerciseId = "triceps_rope_pushdown",
        name = "Triceps Rope Pushdown",
        movementPattern = MovementPattern.VERTICAL_PUSH,
    )
    private val DUMBBELL_LATERAL_RAISE = ExerciseDefinition(
        exerciseId = "dumbbell_lateral_raise",
        name = "Dumbbell Lateral Raise",
        movementPattern = MovementPattern.VERTICAL_PUSH,
    )

    private val BARBELL_BACK_SQUAT = ExerciseDefinition(
        exerciseId = "barbell_back_squat",
        name = "Barbell Back Squat",
        movementPattern = MovementPattern.SQUAT,
    )
    private val GOBLET_SQUATS = ExerciseDefinition(
        exerciseId = "goblet_squats",
        name = "Goblet Squats",
        movementPattern = MovementPattern.SQUAT,
    )
    private val BULGARIAN_SPLIT_SQUATS = ExerciseDefinition(
        exerciseId = "bulgarian_split_squats",
        name = "Bulgarian Split Squats",
        movementPattern = MovementPattern.SQUAT,
    )
    private val FRONT_SQUAT = ExerciseDefinition(
        exerciseId = "front_squat",
        name = "Front Squat",
        movementPattern = MovementPattern.SQUAT,
    )
    private val LEG_EXTENSION = ExerciseDefinition(
        exerciseId = "leg_extension",
        name = "Leg Extension",
        movementPattern = MovementPattern.SQUAT,
    )
    private val STANDING_CALF_RAISE = ExerciseDefinition(
        exerciseId = "standing_calf_raise",
        name = "Standing Calf Raise",
        movementPattern = MovementPattern.SQUAT,
    )

    private val CONVENTIONAL_DEADLIFT = ExerciseDefinition(
        exerciseId = "conventional_deadlift",
        name = "Conventional Deadlift",
        movementPattern = MovementPattern.HINGE,
    )
    private val ROMANIAN_DEADLIFT = ExerciseDefinition(
        exerciseId = "romanian_deadlift",
        name = "Romanian Deadlift (RDL)",
        movementPattern = MovementPattern.HINGE,
    )
    private val SINGLE_LEG_RDL = ExerciseDefinition(
        exerciseId = "single_leg_rdl",
        name = "Single-Leg RDL",
        movementPattern = MovementPattern.HINGE,
    )
    private val KICKSTAND_RDLS = ExerciseDefinition(
        exerciseId = "kickstand_rdls",
        name = "Kickstand RDLs",
        movementPattern = MovementPattern.HINGE,
    )
    private val LEG_CURL = ExerciseDefinition(
        exerciseId = "leg_curl",
        name = "Seated / Lying Leg Curl",
        movementPattern = MovementPattern.HINGE,
    )

    private val PULL_UPS_NEGATIVES = ExerciseDefinition(
        exerciseId = "pull_ups_negatives",
        name = "Pull-ups + Negatives",
        movementPattern = MovementPattern.VERTICAL_PULL,
    )
    private val ASSISTED_PULL_UPS = ExerciseDefinition(
        exerciseId = "assisted_pull_ups",
        name = "Assisted Pull-ups",
        movementPattern = MovementPattern.VERTICAL_PULL,
    )
    private val SINGLE_ARM_LAT_PULLDOWNS = ExerciseDefinition(
        exerciseId = "single_arm_lat_pulldowns",
        name = "Single-Arm Lat Pulldowns",
        movementPattern = MovementPattern.VERTICAL_PULL,
    )
    private val WIDE_GRIP_LAT_PULLDOWN = ExerciseDefinition(
        exerciseId = "wide_grip_lat_pulldown",
        name = "Wide-Grip Lat Pulldown",
        movementPattern = MovementPattern.VERTICAL_PULL,
    )
    private val DUMBBELL_BICEPS_CURL = ExerciseDefinition(
        exerciseId = "dumbbell_biceps_curl",
        name = "Dumbbell Biceps Curl",
        movementPattern = MovementPattern.VERTICAL_PULL,
    )

    private val FACE_PULLS = ExerciseDefinition(
        exerciseId = "face_pulls",
        name = "Face Pulls",
        movementPattern = MovementPattern.HORIZONTAL_PULL,
    )
    private val SEATED_CABLE_ROW = ExerciseDefinition(
        exerciseId = "seated_cable_row",
        name = "Seated Cable Row",
        movementPattern = MovementPattern.HORIZONTAL_PULL,
    )
    private val SINGLE_ARM_DB_ROW = ExerciseDefinition(
        exerciseId = "single_arm_db_row",
        name = "Single-Arm DB Row",
        movementPattern = MovementPattern.HORIZONTAL_PULL,
    )
    private val CHEST_SUPPORTED_DB_ROW = ExerciseDefinition(
        exerciseId = "chest_supported_db_row",
        name = "Chest-Supported DB Row",
        movementPattern = MovementPattern.HORIZONTAL_PULL,
    )
    private val HAMMER_CURL = ExerciseDefinition(
        exerciseId = "hammer_curl",
        name = "Hammer Curl",
        movementPattern = MovementPattern.HORIZONTAL_PULL,
    )

    private val HANGING_LEG_RAISES = ExerciseDefinition(
        exerciseId = "hanging_leg_raises",
        name = "Hanging Leg Raises",
        movementPattern = MovementPattern.CORE,
    )
    private val LYING_LEG_RAISES = ExerciseDefinition(
        exerciseId = "lying_leg_raises",
        name = "Lying Leg Raises",
        movementPattern = MovementPattern.CORE,
    )
    private val HOLLOW_BODY_HOLD = ExerciseDefinition(
        exerciseId = "hollow_body_hold",
        name = "Hollow Body Hold",
        movementPattern = MovementPattern.CORE,
        isTimedDefault = true,
    )
    private val HANGING_KNEE_RAISES = ExerciseDefinition(
        exerciseId = "hanging_knee_raises",
        name = "Hanging Knee Raises",
        movementPattern = MovementPattern.CORE,
        isTimedDefault = true,
    )
    private val WEIGHTED_RUSSIAN_TWISTS = ExerciseDefinition(
        exerciseId = "weighted_russian_twists",
        name = "Weighted Russian Twists",
        movementPattern = MovementPattern.CORE,
        isTimedDefault = true,
    )
    private val PLANK_REACH_OUTS = ExerciseDefinition(
        exerciseId = "plank_reach_outs",
        name = "Plank Reach Outs",
        movementPattern = MovementPattern.CORE,
        isTimedDefault = true,
    )

    private val FARMERS_CARRIES = ExerciseDefinition(
        exerciseId = "farmers_carries",
        name = "Farmer's Carries",
        movementPattern = MovementPattern.CARRY,
        isTimedDefault = true,
    )
    private val SUITCASE_CARRIES = ExerciseDefinition(
        exerciseId = "suitcase_carries",
        name = "Suitcase Carries",
        movementPattern = MovementPattern.CARRY,
        isTimedDefault = true,
    )

    /**
     * Single-joint isolation accessories excluded from automatic same-pattern Beginner swaps on
     * multi-joint compounds unless explicitly mapped in [CURATED_SWAP_IDS_BY_EXERCISE].
     */
    private val ISOLATION_ACCESSORY_IDS: Set<String> = setOf(
        CABLE_TRICEPS_EXTENSION.exerciseId,
        DUMBBELL_TRICEPS_EXTENSION.exerciseId,
        TRICEPS_ROPE_PUSHDOWN.exerciseId,
        DUMBBELL_LATERAL_RAISE.exerciseId,
        LEG_EXTENSION.exerciseId,
        STANDING_CALF_RAISE.exerciseId,
        LEG_CURL.exerciseId,
        DUMBBELL_BICEPS_CURL.exerciseId,
        HAMMER_CURL.exerciseId,
    )

    private val CURATED_SWAP_IDS_BY_EXERCISE: Map<String, List<String>> = mapOf(
        WEIGHTED_BODYWEIGHT_DIPS.exerciseId to listOf(
            CABLE_TRICEPS_EXTENSION.exerciseId,
            DUMBBELL_TRICEPS_EXTENSION.exerciseId,
            TRICEPS_ROPE_PUSHDOWN.exerciseId,
            CLOSE_GRIP_BENCH_PRESS.exerciseId,
            WEIGHTED_PUSH_UPS.exerciseId,
            DUMBBELL_FLOOR_PRESS.exerciseId,
        ),
        BARBELL_BENCH_PRESS.exerciseId to listOf(
            CLOSE_GRIP_BENCH_PRESS.exerciseId,
            DUMBBELL_FLOOR_PRESS.exerciseId,
            INCLINE_DB_BENCH_PRESS.exerciseId,
            WEIGHTED_BODYWEIGHT_DIPS.exerciseId,
        ),
        OVERHEAD_BARBELL_PRESS.exerciseId to listOf(
            NEUTRAL_GRIP_DB_PRESS.exerciseId,
            SEATED_DB_SHOULDER_PRESS.exerciseId,
            INCLINE_DB_BENCH_PRESS.exerciseId,
        ),
        PULL_UPS_NEGATIVES.exerciseId to listOf(
            ASSISTED_PULL_UPS.exerciseId,
            WIDE_GRIP_LAT_PULLDOWN.exerciseId,
            SINGLE_ARM_LAT_PULLDOWNS.exerciseId,
        ),
        ASSISTED_PULL_UPS.exerciseId to listOf(
            SINGLE_ARM_LAT_PULLDOWNS.exerciseId,
            WIDE_GRIP_LAT_PULLDOWN.exerciseId,
            PULL_UPS_NEGATIVES.exerciseId,
            CHEST_SUPPORTED_DB_ROW.exerciseId,
        ),
        SEATED_CABLE_ROW.exerciseId to listOf(
            CHEST_SUPPORTED_DB_ROW.exerciseId,
            SINGLE_ARM_DB_ROW.exerciseId,
            FACE_PULLS.exerciseId,
        ),
        BARBELL_BACK_SQUAT.exerciseId to listOf(
            FRONT_SQUAT.exerciseId,
            GOBLET_SQUATS.exerciseId,
            BULGARIAN_SPLIT_SQUATS.exerciseId,
        ),
        CONVENTIONAL_DEADLIFT.exerciseId to listOf(
            ROMANIAN_DEADLIFT.exerciseId,
            SINGLE_LEG_RDL.exerciseId,
            KICKSTAND_RDLS.exerciseId,
        ),
    )

    private val RELATED_PATTERNS_BY_PATTERN: Map<MovementPattern, List<MovementPattern>> = mapOf(
        MovementPattern.VERTICAL_PUSH to listOf(MovementPattern.HORIZONTAL_PUSH),
        MovementPattern.HORIZONTAL_PUSH to listOf(MovementPattern.VERTICAL_PUSH),
        MovementPattern.SQUAT to listOf(MovementPattern.HINGE),
        MovementPattern.HINGE to listOf(MovementPattern.SQUAT),
        MovementPattern.VERTICAL_PULL to listOf(MovementPattern.HORIZONTAL_PULL),
        MovementPattern.HORIZONTAL_PULL to listOf(MovementPattern.VERTICAL_PULL),
        MovementPattern.CORE to listOf(MovementPattern.CARRY),
        MovementPattern.CARRY to listOf(MovementPattern.CORE),
    )

    /**
     * Resolves curated and extended swap options for [currentExerciseId] and [currentPattern]
     * according to the athlete's active [mode].
     *
     * @param currentExerciseId Identifier of the active exercise slot being swapped.
     * @param currentPattern Biomechanical [MovementPattern] of the active exercise slot.
     * @param availableExercises Complete Movement-Pattern Exercise Library available on device.
     * @param mode Active [GymExperienceMode] (`BEGINNER` vs. `ADVANCED`).
     * @return [SwapSubstituteOptions] containing curated matches and optional extended substitutes.
     */
    fun resolveSwapCandidates(
        currentExerciseId: String,
        currentPattern: MovementPattern,
        availableExercises: List<ExerciseDefinition>,
        mode: GymExperienceMode,
    ): SwapSubstituteOptions {
        val curatedCombined = resolveCuratedSubstitutes(
            currentExerciseId = currentExerciseId,
            currentPattern = currentPattern,
            availableExercises = availableExercises,
        )
        if (mode == GymExperienceMode.BEGINNER) {
            return SwapSubstituteOptions(
                curatedSubstitutes = curatedCombined,
                extendedSubstitutes = emptyList(),
            )
        }
        val extended = resolveExtendedSubstitutes(
            currentExerciseId = currentExerciseId,
            currentPattern = currentPattern,
            availableExercises = availableExercises,
            curatedIds = curatedCombined.mapTo(HashSet()) { it.exerciseId },
        )
        return SwapSubstituteOptions(
            curatedSubstitutes = curatedCombined,
            extendedSubstitutes = extended,
        )
    }

    /**
     * Resolves curated substitutes for [currentExerciseId], excluding unmapped single-joint
     * isolation accessories when swapping a compound movement in Beginner mode.
     *
     * @param currentExerciseId Identifier of the active exercise slot being swapped.
     * @param currentPattern Biomechanical [MovementPattern] of the active exercise slot.
     * @param availableExercises Complete Movement-Pattern Exercise Library available on device.
     * @return Deduplicated list of curated substitute [ExerciseDefinition] candidates.
     */
    private fun resolveCuratedSubstitutes(
        currentExerciseId: String,
        currentPattern: MovementPattern,
        availableExercises: List<ExerciseDefinition>,
    ): List<ExerciseDefinition> {
        val byId = availableExercises.associateBy(ExerciseDefinition::exerciseId)
        val curatedExplicit = CURATED_SWAP_IDS_BY_EXERCISE[currentExerciseId].orEmpty()
            .mapNotNull { id -> byId[id] }
            .filter { candidate -> candidate.exerciseId != currentExerciseId }
        val isCurrentIsolation = currentExerciseId in ISOLATION_ACCESSORY_IDS
        val samePattern = availableExercises.filter { candidate ->
            candidate.movementPattern == currentPattern &&
                candidate.exerciseId != currentExerciseId &&
                (isCurrentIsolation || candidate.exerciseId !in ISOLATION_ACCESSORY_IDS)
        }
        return (curatedExplicit + samePattern).distinctBy(ExerciseDefinition::exerciseId)
    }

    /**
     * Resolves Advanced-mode extended substitutes combining remaining same-pattern isolation
     * accessories and biomechanically related cross-pattern movements not already in [curatedIds].
     *
     * @param currentExerciseId Identifier of the active exercise slot being swapped.
     * @param currentPattern Biomechanical [MovementPattern] of the active exercise slot.
     * @param availableExercises Complete Movement-Pattern Exercise Library available on device.
     * @param curatedIds Exercise IDs already surfaced in `curatedSubstitutes`.
     * @return Ordered list of extended [ExerciseDefinition] candidates for Advanced mode.
     */
    private fun resolveExtendedSubstitutes(
        currentExerciseId: String,
        currentPattern: MovementPattern,
        availableExercises: List<ExerciseDefinition>,
        curatedIds: Set<String>,
    ): List<ExerciseDefinition> {
        val relatedPatterns = RELATED_PATTERNS_BY_PATTERN[currentPattern].orEmpty().toSet()
        return availableExercises
            .filter { candidate ->
                candidate.exerciseId != currentExerciseId &&
                    candidate.exerciseId !in curatedIds &&
                    (candidate.movementPattern == currentPattern || candidate.movementPattern in relatedPatterns)
            }
            .sortedBy { candidate ->
                if (candidate.movementPattern == currentPattern) {
                    SAME_PATTERN_EXTENDED_PRIORITY
                } else {
                    RELATED_PATTERN_EXTENDED_PRIORITY
                }
            }
    }

    /**
     * Returns the complete pre-seeded Movement-Pattern Exercise Library spanning all 8
     * [MovementPattern] categories with biomechanically equivalent swap options in every pattern.
     */
    fun defaultExercises(): List<ExerciseDefinition> =
        pressingExercises() +
            lowerBodyExercises() +
            pullingExercises() +
            coreAndCarryExercises()

    /**
     * Returns the 4 personal strength and timed-circuit [WorkoutTemplate] routines from `docs/PRD.md`.
     */
    fun defaultTemplates(): List<WorkoutTemplate> = listOf(
        heavyBenchTemplate(),
        heavySquatTemplate(),
        heavyDeadliftTemplate(),
        homeFullBodyCircuitTemplate(),
    )

    /**
     * Serializes an ordered list of [TemplateExerciseSlot] entries into a deterministic JSON array.
     *
     * @param slots Ordered [TemplateExerciseSlot] list belonging to a workout template.
     */
    fun encodeSlotsJson(slots: List<TemplateExerciseSlot>): String {
        val array = JSONArray()
        slots.forEach { slot ->
            array.put(encodeSingleSlot(slot))
        }
        return array.toString()
    }

    /**
     * Deserializes a JSON array string back into an ordered list of [TemplateExerciseSlot] entries,
     * returning an empty list if [rawJson] is blank or malformed.
     *
     * @param rawJson Persisted `slotsJson` string from `workout_templates`.
     */
    fun decodeSlotsJson(rawJson: String): List<TemplateExerciseSlot> {
        if (rawJson.isBlank()) return emptyList()
        return try {
            val array = JSONArray(rawJson)
            buildList(array.length()) {
                for (index in 0 until array.length()) {
                    decodeSingleSlot(array.optJSONObject(index))?.let(::add)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Returns horizontal and vertical pressing movements for the default exercise catalog.
     */
    private fun pressingExercises(): List<ExerciseDefinition> = listOf(
        BARBELL_BENCH_PRESS,
        DUMBBELL_FLOOR_PRESS,
        INCLINE_DB_BENCH_PRESS,
        WEIGHTED_PUSH_UPS,
        CLOSE_GRIP_BENCH_PRESS,
        OVERHEAD_BARBELL_PRESS,
        NEUTRAL_GRIP_DB_PRESS,
        WEIGHTED_BODYWEIGHT_DIPS,
        SEATED_DB_SHOULDER_PRESS,
        CABLE_TRICEPS_EXTENSION,
        DUMBBELL_TRICEPS_EXTENSION,
        TRICEPS_ROPE_PUSHDOWN,
        DUMBBELL_LATERAL_RAISE,
    )

    /**
     * Returns knee-dominant squat and hip-dominant hinge movements for the default catalog.
     */
    private fun lowerBodyExercises(): List<ExerciseDefinition> = listOf(
        BARBELL_BACK_SQUAT,
        GOBLET_SQUATS,
        BULGARIAN_SPLIT_SQUATS,
        FRONT_SQUAT,
        LEG_EXTENSION,
        STANDING_CALF_RAISE,
        CONVENTIONAL_DEADLIFT,
        ROMANIAN_DEADLIFT,
        SINGLE_LEG_RDL,
        KICKSTAND_RDLS,
        LEG_CURL,
    )

    /**
     * Returns vertical and horizontal pulling movements for the default exercise catalog.
     */
    private fun pullingExercises(): List<ExerciseDefinition> = listOf(
        PULL_UPS_NEGATIVES,
        ASSISTED_PULL_UPS,
        SINGLE_ARM_LAT_PULLDOWNS,
        WIDE_GRIP_LAT_PULLDOWN,
        DUMBBELL_BICEPS_CURL,
        FACE_PULLS,
        SEATED_CABLE_ROW,
        SINGLE_ARM_DB_ROW,
        CHEST_SUPPORTED_DB_ROW,
        HAMMER_CURL,
    )

    /**
     * Returns trunk stability core movements and loaded carries for the default catalog.
     */
    private fun coreAndCarryExercises(): List<ExerciseDefinition> = listOf(
        HANGING_LEG_RAISES,
        LYING_LEG_RAISES,
        HOLLOW_BODY_HOLD,
        HANGING_KNEE_RAISES,
        WEIGHTED_RUSSIAN_TWISTS,
        PLANK_REACH_OUTS,
        FARMERS_CARRIES,
        SUITCASE_CARRIES,
    )

    /**
     * Builds Personal Template #1: Heavy Benchpress Based (`Horizontal Push + Hinge`).
     */
    private fun heavyBenchTemplate(): WorkoutTemplate = WorkoutTemplate(
        templateId = TEMPLATE_HEAVY_BENCH,
        title = "Heavy Benchpress Based",
        focusBadge = "Horizontal Push + Hinge",
        isTimedCircuit = false,
        workSeconds = NO_CIRCUIT_INTERVAL_SECONDS,
        transitionSeconds = NO_CIRCUIT_INTERVAL_SECONDS,
        restSeconds = BENCH_REST_SECONDS,
        roundsCount = STRAIGHT_SET_ROUNDS,
        slots = listOf(
            buildSlot(BARBELL_BENCH_PRESS, PRIMARY_COMPOUND_SETS, FIVE_REPS, BENCH_DEFAULT_WEIGHT_LBS, includeWarmupSet = true, includeTopSet = true),
            buildSlot(ROMANIAN_DEADLIFT, ACCESSORY_SETS, EIGHT_REPS, RDL_DEFAULT_WEIGHT_LBS),
            buildSlot(FACE_PULLS, ACCESSORY_SETS, FIFTEEN_REPS, FACE_PULL_DEFAULT_WEIGHT_LBS),
            buildSlot(WEIGHTED_BODYWEIGHT_DIPS, ACCESSORY_SETS, EIGHT_REPS, ZERO_WEIGHT_LBS),
            buildSlot(HANGING_LEG_RAISES, ACCESSORY_SETS, TEN_REPS, ZERO_WEIGHT_LBS),
        ),
    )

    /**
     * Builds Personal Template #2: Heavy Squat Based (`Quad Squat + Vertical Pull`).
     */
    private fun heavySquatTemplate(): WorkoutTemplate = WorkoutTemplate(
        templateId = TEMPLATE_HEAVY_SQUAT,
        title = "Heavy Squat Based",
        focusBadge = "Quad Squat + Vertical Pull",
        isTimedCircuit = false,
        workSeconds = NO_CIRCUIT_INTERVAL_SECONDS,
        transitionSeconds = NO_CIRCUIT_INTERVAL_SECONDS,
        restSeconds = HEAVY_LOWER_REST_SECONDS,
        roundsCount = STRAIGHT_SET_ROUNDS,
        slots = listOf(
            buildSlot(BARBELL_BACK_SQUAT, PRIMARY_COMPOUND_SETS, FIVE_REPS, SQUAT_DEFAULT_WEIGHT_LBS, includeWarmupSet = true, includeTopSet = true),
            buildSlot(ASSISTED_PULL_UPS, ACCESSORY_SETS, EIGHT_REPS, ZERO_WEIGHT_LBS),
            buildSlot(FACE_PULLS, ACCESSORY_SETS, FIFTEEN_REPS, FACE_PULL_DEFAULT_WEIGHT_LBS),
            buildSlot(BULGARIAN_SPLIT_SQUATS, ACCESSORY_SETS, EIGHT_REPS, SPLIT_SQUAT_DEFAULT_WEIGHT_LBS),
            buildSlot(HOLLOW_BODY_HOLD, ACCESSORY_SETS, HOLD_OR_CARRY_SECONDS, ZERO_WEIGHT_LBS, isTimed = true),
        ),
    )

    /**
     * Builds Personal Template #3: Heavy Deadlift Based (`Posterior Hinge + Overhead Press`).
     */
    private fun heavyDeadliftTemplate(): WorkoutTemplate = WorkoutTemplate(
        templateId = TEMPLATE_HEAVY_DEADLIFT,
        title = "Heavy Deadlift Based",
        focusBadge = "Posterior Hinge + Overhead Press",
        isTimedCircuit = false,
        workSeconds = NO_CIRCUIT_INTERVAL_SECONDS,
        transitionSeconds = NO_CIRCUIT_INTERVAL_SECONDS,
        restSeconds = HEAVY_LOWER_REST_SECONDS,
        roundsCount = STRAIGHT_SET_ROUNDS,
        slots = listOf(
            buildSlot(CONVENTIONAL_DEADLIFT, PRIMARY_COMPOUND_SETS, FIVE_REPS, DEADLIFT_DEFAULT_WEIGHT_LBS, includeWarmupSet = true, includeTopSet = true),
            buildSlot(OVERHEAD_BARBELL_PRESS, ACCESSORY_SETS, SIX_REPS, OHP_DEFAULT_WEIGHT_LBS),
            buildSlot(SEATED_CABLE_ROW, ACCESSORY_SETS, TEN_REPS, CABLE_ROW_DEFAULT_WEIGHT_LBS),
            buildSlot(WEIGHTED_BODYWEIGHT_DIPS, ACCESSORY_SETS, EIGHT_REPS, ZERO_WEIGHT_LBS),
            buildSlot(FARMERS_CARRIES, ACCESSORY_SETS, HOLD_OR_CARRY_SECONDS, FARMERS_CARRY_DEFAULT_WEIGHT_LBS, isTimed = true),
        ),
    )

    /**
     * Builds Personal Template #4: Home Full Body Timed Circuit (`45s / 30s / 90s × 3 + Core`).
     */
    private fun homeFullBodyCircuitTemplate(): WorkoutTemplate = WorkoutTemplate(
        templateId = TEMPLATE_HOME_CIRCUIT,
        title = "Home Full Body (Timed Circuit)",
        focusBadge = "45s / 30s / 90s × 3 + Core",
        isTimedCircuit = true,
        workSeconds = CIRCUIT_WORK_SECONDS,
        transitionSeconds = CIRCUIT_TRANSITION_SECONDS,
        restSeconds = CIRCUIT_REST_SECONDS,
        roundsCount = CIRCUIT_ROUNDS,
        slots = circuitMainStationSlots() + circuitCoreFinisherSlots(),
    )

    /**
     * Builds the 5 primary 45-second strength stations for the Home Full Body Timed Circuit.
     */
    private fun circuitMainStationSlots(): List<TemplateExerciseSlot> = listOf(
        buildSlot(PULL_UPS_NEGATIVES, ACCESSORY_SETS, CIRCUIT_WORK_SECONDS, ZERO_WEIGHT_LBS, isTimed = true),
        buildSlot(GOBLET_SQUATS, ACCESSORY_SETS, CIRCUIT_WORK_SECONDS, GOBLET_SQUAT_CIRCUIT_WEIGHT_LBS, isTimed = true),
        buildSlot(NEUTRAL_GRIP_DB_PRESS, ACCESSORY_SETS, CIRCUIT_WORK_SECONDS, NEUTRAL_DB_PRESS_CIRCUIT_WEIGHT_LBS, isTimed = true),
        buildSlot(KICKSTAND_RDLS, ACCESSORY_SETS, CIRCUIT_WORK_SECONDS, KICKSTAND_RDL_CIRCUIT_WEIGHT_LBS, isTimed = true),
        buildSlot(DUMBBELL_FLOOR_PRESS, ACCESSORY_SETS, CIRCUIT_WORK_SECONDS, FLOOR_PRESS_CIRCUIT_WEIGHT_LBS, isTimed = true),
    )

    /**
     * Builds the 4-exercise 20-second Core Finisher block for the Home Full Body Timed Circuit.
     */
    private fun circuitCoreFinisherSlots(): List<TemplateExerciseSlot> = listOf(
        buildSlot(HANGING_KNEE_RAISES, CORE_FINISHER_SETS, CORE_FINISHER_SECONDS, ZERO_WEIGHT_LBS, isTimed = true),
        buildSlot(WEIGHTED_RUSSIAN_TWISTS, CORE_FINISHER_SETS, CORE_FINISHER_SECONDS, ZERO_WEIGHT_LBS, isTimed = true),
        buildSlot(PLANK_REACH_OUTS, CORE_FINISHER_SETS, CORE_FINISHER_SECONDS, ZERO_WEIGHT_LBS, isTimed = true),
        buildSlot(HOLLOW_BODY_HOLD, CORE_FINISHER_SETS, CORE_FINISHER_SECONDS, ZERO_WEIGHT_LBS, isTimed = true),
    )

    /**
     * Constructs a [TemplateExerciseSlot] linked to [exercise].
     *
     * @param exercise Canonical [ExerciseDefinition] occupying the slot.
     * @param targetSets Number of sets cloned into a live session.
     * @param targetRepsOrSeconds Target repetitions or timed interval seconds.
     * @param defaultWeightLbs Default external load in pounds.
     * @param isTimed Whether sets track seconds rather than repetitions.
     * @param includeWarmupSet Whether Set 1 defaults to `SetType.WARMUP`.
     * @param includeTopSet Whether the primary heavy set defaults to `SetType.TOP`.
     */
    private fun buildSlot(
        exercise: ExerciseDefinition,
        targetSets: Int,
        targetRepsOrSeconds: Int,
        defaultWeightLbs: Double = ZERO_WEIGHT_LBS,
        isTimed: Boolean = exercise.isTimedDefault,
        includeWarmupSet: Boolean = false,
        includeTopSet: Boolean = false,
    ): TemplateExerciseSlot = TemplateExerciseSlot(
        exerciseId = exercise.exerciseId,
        exerciseName = exercise.name,
        movementPattern = exercise.movementPattern,
        targetSets = targetSets,
        targetRepsOrSeconds = targetRepsOrSeconds,
        defaultWeightLbs = defaultWeightLbs,
        isTimed = isTimed,
        includeWarmupSet = includeWarmupSet,
        includeTopSet = includeTopSet,
    )

    /**
     * Converts a single [TemplateExerciseSlot] into a [JSONObject].
     *
     * @param slot Template exercise slot to serialize.
     */
    private fun encodeSingleSlot(slot: TemplateExerciseSlot): JSONObject =
        JSONObject()
            .put(KEY_EXERCISE_ID, slot.exerciseId)
            .put(KEY_EXERCISE_NAME, slot.exerciseName)
            .put(KEY_MOVEMENT_PATTERN, slot.movementPattern.name)
            .put(KEY_TARGET_SETS, slot.targetSets)
            .put(KEY_TARGET_REPS_OR_SECONDS, slot.targetRepsOrSeconds)
            .put(KEY_DEFAULT_WEIGHT_LBS, slot.defaultWeightLbs)
            .put(KEY_IS_TIMED, slot.isTimed)
            .put(KEY_INCLUDE_WARMUP_SET, slot.includeWarmupSet)
            .put(KEY_INCLUDE_TOP_SET, slot.includeTopSet)

    /**
     * Parses a [JSONObject] into a [TemplateExerciseSlot], returning `null` if required identity
     * fields (`exerciseId` or `exerciseName`) are missing.
     *
     * @param jsonObject Optional JSON slot item read from a `slotsJson` array.
     */
    private fun decodeSingleSlot(jsonObject: JSONObject?): TemplateExerciseSlot? {
        if (jsonObject == null) return null
        val exerciseId = jsonObject.optString(KEY_EXERCISE_ID, "").trim()
        val exerciseName = jsonObject.optString(KEY_EXERCISE_NAME, "").trim()
        if (exerciseId.isEmpty() || exerciseName.isEmpty()) return null
        val rawWeight = jsonObject.optDouble(KEY_DEFAULT_WEIGHT_LBS, ZERO_WEIGHT_LBS)
        val safeWeight = if (rawWeight.isFinite()) rawWeight.coerceAtLeast(ZERO_WEIGHT_LBS) else ZERO_WEIGHT_LBS
        return TemplateExerciseSlot(
            exerciseId = exerciseId,
            exerciseName = exerciseName,
            movementPattern = MovementPattern.fromStoredName(jsonObject.optString(KEY_MOVEMENT_PATTERN)),
            targetSets = jsonObject.optInt(KEY_TARGET_SETS, MIN_DECODED_POSITIVE).coerceAtLeast(MIN_DECODED_POSITIVE),
            targetRepsOrSeconds = jsonObject
                .optInt(KEY_TARGET_REPS_OR_SECONDS, MIN_DECODED_POSITIVE)
                .coerceAtLeast(MIN_DECODED_POSITIVE),
            defaultWeightLbs = safeWeight,
            isTimed = jsonObject.optBoolean(KEY_IS_TIMED, false),
            includeWarmupSet = jsonObject.optBoolean(KEY_INCLUDE_WARMUP_SET, false),
            includeTopSet = jsonObject.optBoolean(KEY_INCLUDE_TOP_SET, false),
        )
    }
}
