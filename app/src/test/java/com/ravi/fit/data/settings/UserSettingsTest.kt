package com.ravi.fit.data.settings

import com.ravi.fit.domain.coach.GeminiCoachModel
import com.ravi.fit.domain.coach.GeminiModelOption
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests verifying [UserSettings] defaults, physiological heart-rate clamping,
 * weekly session goal bounds, and leg-fatigue recovery ceiling calculations.
 */
class UserSettingsTest {

    /**
     * Verifies that a default-constructed [UserSettings] matches the `v0` product specification.
     */
    @Test
    fun defaultValues_matchProductSpecification() {
        val settings = UserSettings()

        assertSettingsEquals(
            actual = settings,
            expectedFloorBpm = 126,
            expectedCeilingBpm = 144,
            expectedWeeklyGoal = 3,
            expectedStage = RunningStage.BASE_BUILDER_60M
        )
    }

    /**
     * Verifies that [sanitizeSettings] preserves valid in-range values and the supplied [RunningStage].
     */
    @Test
    fun sanitizeSettings_withValidInputs_preservesAllValuesAndStage() {
        val sanitized = sanitizeSettings(
            rawFloorBpm = 130,
            rawCeilingBpm = 148,
            rawWeeklyGoal = 5,
            stage = RunningStage.NRC_PLAN_LOG
        )

        assertSettingsEquals(
            actual = sanitized,
            expectedFloorBpm = 130,
            expectedCeilingBpm = 148,
            expectedWeeklyGoal = 5,
            expectedStage = RunningStage.NRC_PLAN_LOG
        )
    }

    /**
     * Verifies that [sanitizeSettings] clamps a floor below [UserSettings.MIN_BPM] up to `80` BPM.
     */
    @Test
    fun sanitizeSettings_withFloorBelowMinimum_clampsFloorToEightyBpm() {
        val sanitized = sanitizeSettings(
            rawFloorBpm = 62,
            rawCeilingBpm = 144,
            rawWeeklyGoal = 4,
            stage = RunningStage.BASE_BUILDER_60M
        )

        assertSettingsEquals(
            actual = sanitized,
            expectedFloorBpm = 80,
            expectedCeilingBpm = 144,
            expectedWeeklyGoal = 4,
            expectedStage = RunningStage.BASE_BUILDER_60M
        )
    }

    /**
     * Verifies that [sanitizeSettings] clamps a floor above `200` BPM (`MAX_BPM - MIN_ZONE_GAP_BPM`)
     * to `200` BPM and raises the ceiling to `210` BPM to preserve the 10 BPM spread.
     */
    @Test
    fun sanitizeSettings_withFloorAboveTwoHundred_clampsFloorToTwoHundredAndCeilingToMax() {
        val sanitized = sanitizeSettings(
            rawFloorBpm = 205,
            rawCeilingBpm = 208,
            rawWeeklyGoal = 3,
            stage = RunningStage.NRC_PLAN_LOG
        )

        assertSettingsEquals(
            actual = sanitized,
            expectedFloorBpm = 200,
            expectedCeilingBpm = 210,
            expectedWeeklyGoal = 3,
            expectedStage = RunningStage.NRC_PLAN_LOG
        )
    }

    /**
     * Verifies that [sanitizeSettings] clamps a ceiling below `floor + 10` up to the minimum spread.
     */
    @Test
    fun sanitizeSettings_withCeilingBelowFloorPlusTen_clampsCeilingToMinimumGap() {
        val narrowGap = sanitizeSettings(
            rawFloorBpm = 130,
            rawCeilingBpm = 135,
            rawWeeklyGoal = 3,
            stage = RunningStage.BASE_BUILDER_60M
        )
        val invertedBounds = sanitizeSettings(
            rawFloorBpm = 150,
            rawCeilingBpm = 120,
            rawWeeklyGoal = 4,
            stage = RunningStage.NRC_PLAN_LOG
        )

        assertSettingsEquals(
            actual = narrowGap,
            expectedFloorBpm = 130,
            expectedCeilingBpm = 140,
            expectedWeeklyGoal = 3,
            expectedStage = RunningStage.BASE_BUILDER_60M
        )
        assertSettingsEquals(
            actual = invertedBounds,
            expectedFloorBpm = 150,
            expectedCeilingBpm = 160,
            expectedWeeklyGoal = 4,
            expectedStage = RunningStage.NRC_PLAN_LOG
        )
    }

    /**
     * Verifies that [sanitizeSettings] clamps a ceiling above [UserSettings.MAX_BPM] down to `210` BPM.
     */
    @Test
    fun sanitizeSettings_withCeilingAboveMaximum_clampsCeilingToTwoHundredTenBpm() {
        val sanitized = sanitizeSettings(
            rawFloorBpm = 140,
            rawCeilingBpm = 235,
            rawWeeklyGoal = 6,
            stage = RunningStage.BASE_BUILDER_60M
        )

        assertSettingsEquals(
            actual = sanitized,
            expectedFloorBpm = 140,
            expectedCeilingBpm = 210,
            expectedWeeklyGoal = 6,
            expectedStage = RunningStage.BASE_BUILDER_60M
        )
    }

    /**
     * Verifies that [sanitizeSettings] clamps weekly session goals below `3` and above `6`.
     */
    @Test
    fun sanitizeSettings_withWeeklyGoalOutOfRange_clampsBetweenThreeAndSix() {
        val belowMinimum = sanitizeSettings(
            rawFloorBpm = 126,
            rawCeilingBpm = 144,
            rawWeeklyGoal = 1,
            stage = RunningStage.NRC_PLAN_LOG
        )
        val aboveMaximum = sanitizeSettings(
            rawFloorBpm = 126,
            rawCeilingBpm = 144,
            rawWeeklyGoal = 9,
            stage = RunningStage.BASE_BUILDER_60M
        )

        assertEquals(3, belowMinimum.weeklyGoalSessions)
        assertEquals(RunningStage.NRC_PLAN_LOG, belowMinimum.runningStage)
        assertEquals(6, aboveMaximum.weeklyGoalSessions)
        assertEquals(RunningStage.BASE_BUILDER_60M, aboveMaximum.runningStage)
    }

    /**
     * Verifies normal `+1`, `-1`, `+5`, and `-5` adjustments via [adjustFloorBpm] without mutating other fields.
     */
    @Test
    fun adjustFloorBpm_withStandardSteps_updatesFloorAndPreservesOtherFields() {
        val base = createSettings(
            floorBpm = 126,
            ceilingBpm = 144,
            weeklyGoal = 4,
            stage = RunningStage.NRC_PLAN_LOG
        )

        assertEquals(127, adjustFloorBpm(base, deltaBpm = 1).zone2FloorBpm)
        assertEquals(125, adjustFloorBpm(base, deltaBpm = -1).zone2FloorBpm)
        assertEquals(131, adjustFloorBpm(base, deltaBpm = 5).zone2FloorBpm)

        val minusFive = adjustFloorBpm(base, deltaBpm = -5)
        assertSettingsEquals(
            actual = minusFive,
            expectedFloorBpm = 121,
            expectedCeilingBpm = 144,
            expectedWeeklyGoal = 4,
            expectedStage = RunningStage.NRC_PLAN_LOG
        )
    }

    /**
     * Verifies that [adjustFloorBpm] clamps at [UserSettings.MIN_BPM] (`80`) and `ceiling - 10` (`134` for `144`).
     */
    @Test
    fun adjustFloorBpm_atLowerAndUpperBounds_clampsToEightyAndCeilingMinusTen() {
        val nearMin = createSettings(floorBpm = 82, ceilingBpm = 144)
        val nearGapLimit = createSettings(floorBpm = 132, ceilingBpm = 144)

        val clampedLow = adjustFloorBpm(nearMin, deltaBpm = -5)
        val clampedAtMin = adjustFloorBpm(clampedLow, deltaBpm = -1)
        val clampedHigh = adjustFloorBpm(nearGapLimit, deltaBpm = 5)
        val clampedAtGap = adjustFloorBpm(clampedHigh, deltaBpm = 1)

        assertEquals(80, clampedLow.zone2FloorBpm)
        assertEquals(80, clampedAtMin.zone2FloorBpm)
        assertEquals(134, clampedHigh.zone2FloorBpm)
        assertEquals(134, clampedAtGap.zone2FloorBpm)
    }

    /**
     * Verifies normal `+1` and `-1` adjustments via [adjustCeilingBpm] without mutating other fields.
     */
    @Test
    fun adjustCeilingBpm_withStandardSteps_updatesCeilingAndPreservesOtherFields() {
        val base = createSettings(
            floorBpm = 126,
            ceilingBpm = 144,
            weeklyGoal = 5,
            stage = RunningStage.NRC_PLAN_LOG
        )

        assertEquals(145, adjustCeilingBpm(base, deltaBpm = 1).zone2CeilingBpm)

        val minusOne = adjustCeilingBpm(base, deltaBpm = -1)
        assertSettingsEquals(
            actual = minusOne,
            expectedFloorBpm = 126,
            expectedCeilingBpm = 143,
            expectedWeeklyGoal = 5,
            expectedStage = RunningStage.NRC_PLAN_LOG
        )
    }

    /**
     * Verifies that [adjustCeilingBpm] clamps at `floor + 10` (`136` for `126`) and [UserSettings.MAX_BPM] (`210`).
     */
    @Test
    fun adjustCeilingBpm_atLowerAndUpperBounds_clampsToFloorPlusTenAndTwoHundredTen() {
        val nearGapLimit = createSettings(floorBpm = 126, ceilingBpm = 138)
        val nearMax = createSettings(floorBpm = 126, ceilingBpm = 208)

        val clampedLow = adjustCeilingBpm(nearGapLimit, deltaBpm = -5)
        val clampedAtGap = adjustCeilingBpm(clampedLow, deltaBpm = -1)
        val clampedHigh = adjustCeilingBpm(nearMax, deltaBpm = 5)
        val clampedAtMax = adjustCeilingBpm(clampedHigh, deltaBpm = 1)

        assertEquals(136, clampedLow.zone2CeilingBpm)
        assertEquals(136, clampedAtGap.zone2CeilingBpm)
        assertEquals(210, clampedHigh.zone2CeilingBpm)
        assertEquals(210, clampedAtMax.zone2CeilingBpm)
    }

    /**
     * Verifies that [adjustWeeklyGoal] steps cleanly from `3 -> 4 -> 5 -> 6` and clamps at `3` and `6`.
     */
    @Test
    fun adjustWeeklyGoal_steppingAndBoundaryClamping_staysWithinThreeToSix() {
        val goal3 = createSettings(weeklyGoal = 3)
        val goal4 = adjustWeeklyGoal(goal3, deltaSessions = 1)
        val goal5 = adjustWeeklyGoal(goal4, deltaSessions = 1)
        val goal6 = adjustWeeklyGoal(goal5, deltaSessions = 1)

        assertEquals(4, goal4.weeklyGoalSessions)
        assertEquals(5, goal5.weeklyGoalSessions)
        assertEquals(6, goal6.weeklyGoalSessions)
        assertEquals(6, adjustWeeklyGoal(goal6, deltaSessions = 1).weeklyGoalSessions)
        assertEquals(3, adjustWeeklyGoal(goal3, deltaSessions = -1).weeklyGoalSessions)
    }

    /**
     * Verifies that [recoveryCeilingBpm] subtracts `5` BPM normally (`139` for `144`) and never
     * drops below [UserSettings.zone2FloorBpm] when the gap is smaller than `5` BPM.
     */
    @Test
    fun recoveryCeilingBpm_subtractsOffsetAndRespectsFloorSafetyBound() {
        val defaultSettings = createSettings(floorBpm = 126, ceilingBpm = 144)
        val minimumValidGap = createSettings(floorBpm = 126, ceilingBpm = 136)
        val narrowCustomGap = createSettings(floorBpm = 135, ceilingBpm = 138)

        assertEquals(139, recoveryCeilingBpm(defaultSettings))
        assertEquals(131, recoveryCeilingBpm(minimumValidGap))
        assertEquals(135, recoveryCeilingBpm(narrowCustomGap))
    }

    /**
     * Verifies dynamic model ID resolution, display label formatting, and cache sanitization.
     */
    @Test
    fun dynamicCoachModelHelpers_resolveAutoCachedAndCustomModelsSafely() {
        val defaultSettings = UserSettings()
        assertEquals(GeminiModelOption.AUTO_MODEL_ID, defaultSettings.selectedCoachModelId)
        assertEquals("Auto (Latest)", defaultSettings.resolveSelectedModelDisplayLabel())
        assertEquals(GeminiCoachModel.GEMINI_2_5_PRO.modelId, defaultSettings.resolveEffectiveCoachModelId())

        val cached = listOf(
            GeminiModelOption(modelId = "gemini-3.1-pro-preview", displayLabel = "Gemini 3.1 Pro"),
            GeminiModelOption(modelId = "gemini-2.5-flash", displayLabel = "Gemini 2.5 Flash"),
        )
        val autoWithCache = defaultSettings.copy(cachedCoachModels = cached)
        assertEquals("gemini-3.1-pro-preview", autoWithCache.resolveEffectiveCoachModelId())

        val explicitCustom = autoWithCache.copy(selectedCoachModelId = "gemini-2.5-flash")
        assertEquals("gemini-2.5-flash", explicitCustom.resolveEffectiveCoachModelId())
        assertEquals("Gemini 2.5 Flash", explicitCustom.resolveSelectedModelDisplayLabel())

        val sanitized = sanitizeSettings(
            rawFloorBpm = 126,
            rawCeilingBpm = 144,
            rawWeeklyGoal = 3,
            stage = RunningStage.BASE_BUILDER_60M,
            selectedCoachModelId = "models/gemini-3.1-pro-preview",
            cachedCoachModels = listOf(
                GeminiModelOption.AUTO,
                GeminiModelOption(modelId = "bad/id", displayLabel = "Invalid"),
                GeminiModelOption(modelId = "models/gemini-2.5-flash", displayLabel = "Gemini 2.5 Flash"),
                GeminiModelOption(modelId = "gemini-2.5-flash", displayLabel = "Duplicate"),
            ),
        )
        assertEquals("gemini-3.1-pro-preview", sanitized.selectedCoachModelId)
        assertEquals(listOf("gemini-2.5-flash"), sanitized.cachedCoachModels.map { it.modelId })
    }

    /**
     * Creates a [UserSettings] test fixture with configurable properties.
     *
     * @param floorBpm Zone 2 lower heart-rate threshold in beats per minute.
     * @param ceilingBpm Zone 2 upper heart-rate threshold in beats per minute.
     * @param weeklyGoal Target number of weekly hybrid workout sessions.
     * @param stage Active [RunningStage] mode for the fixture.
     * @return Configured [UserSettings] instance.
     */
    private fun createSettings(
        floorBpm: Int = UserSettings.DEFAULT_FLOOR_BPM,
        ceilingBpm: Int = UserSettings.DEFAULT_CEILING_BPM,
        weeklyGoal: Int = UserSettings.DEFAULT_WEEKLY_GOAL,
        stage: RunningStage = RunningStage.BASE_BUILDER_60M
    ): UserSettings = UserSettings(
        zone2FloorBpm = floorBpm,
        zone2CeilingBpm = ceilingBpm,
        weeklyGoalSessions = weeklyGoal,
        runningStage = stage
    )

    /**
     * Asserts that all fields of [actual] match the expected [UserSettings] values.
     *
     * @param actual Resulting [UserSettings] under verification.
     * @param expectedFloorBpm Expected Zone 2 lower heart-rate bound in BPM.
     * @param expectedCeilingBpm Expected Zone 2 upper heart-rate bound in BPM.
     * @param expectedWeeklyGoal Expected weekly session adherence target.
     * @param expectedStage Expected [RunningStage] progression mode.
     */
    private fun assertSettingsEquals(
        actual: UserSettings,
        expectedFloorBpm: Int,
        expectedCeilingBpm: Int,
        expectedWeeklyGoal: Int,
        expectedStage: RunningStage
    ) {
        assertEquals(expectedFloorBpm, actual.zone2FloorBpm)
        assertEquals(expectedCeilingBpm, actual.zone2CeilingBpm)
        assertEquals(expectedWeeklyGoal, actual.weeklyGoalSessions)
        assertEquals(expectedStage, actual.runningStage)
    }
}
