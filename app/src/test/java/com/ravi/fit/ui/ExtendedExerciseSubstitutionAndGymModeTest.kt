package com.ravi.fit.ui

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.health.HealthConnectAvailability
import com.ravi.fit.data.health.HealthConnectGateway
import com.ravi.fit.data.health.HealthConnectManager
import com.ravi.fit.data.health.HealthConnectPermissions
import com.ravi.fit.data.local.ExerciseEntity
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.local.WorkoutTemplateEntity
import com.ravi.fit.data.settings.DataStoreSettingsRepository
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.data.settings.SettingsRepository
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.data.strength.HealthConnectStrengthGateway
import com.ravi.fit.data.strength.OfflineFirstStrengthRepository
import com.ravi.fit.data.strength.StrengthSeedCatalog
import com.ravi.fit.domain.strength.MovementPattern
import com.ravi.fit.ui.navigation.FitApp
import com.ravi.fit.ui.settings.SettingsViewModel
import com.ravi.fit.ui.strength.HapticCueEmitter
import com.ravi.fit.ui.strength.StrengthViewModel
import com.ravi.fit.ui.theme.FitTheme
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * End-to-end unit, DataStore, Room repository, ViewModel, and Robolectric Compose UI test suite
 * covering Issue #22: Extended exercise substitution, Beginner vs. Advanced gym modes, idempotent
 * catalog backfill, and on-the-fly custom exercise swap creation.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ExtendedExerciseSubstitutionAndGymModeTest {

    /** Compose UI rule hosting SimplyFit screens inside Robolectric. */
    @get:Rule
    val composeRule = createComposeRule()

    /** Isolated temporary folder for Preferences DataStore tests. */
    @get:Rule
    val tempFolder = TemporaryFolder()

    private var activeDatabase: FitDatabase? = null
    private var activeViewModelStore: ViewModelStore? = null

    /**
     * Releases ViewModels and in-memory Room resources cleanly after each test.
     */
    @After
    fun tearDown() {
        activeViewModelStore?.clear()
        activeViewModelStore = null
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        activeDatabase?.close()
        activeDatabase = null
    }

    /**
     * Verifies [UserSettings] defaults to [GymExperienceMode.BEGINNER] and [DataStoreSettingsRepository]
     * persists [GymExperienceMode.ADVANCED] / [GymExperienceMode.BEGINNER] plus safe fallback on
     * corrupted DataStore strings.
     */
    @Test
    fun dataStoreSettings_persistsGymExperienceModeAndFallsBackSafely() = runTest {
        assertEquals(GymExperienceMode.BEGINNER, UserSettings().gymExperienceMode)
        val dataStore = createIsolatedDataStore()
        val repository = DataStoreSettingsRepository(dataStore)

        assertEquals(GymExperienceMode.BEGINNER, repository.settingsFlow.first().gymExperienceMode)

        repository.updateGymExperienceMode(GymExperienceMode.ADVANCED)
        assertEquals(GymExperienceMode.ADVANCED, repository.settingsFlow.first().gymExperienceMode)

        repository.updateGymExperienceMode(GymExperienceMode.BEGINNER)
        assertEquals(GymExperienceMode.BEGINNER, repository.settingsFlow.first().gymExperienceMode)

        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("gym_experience_mode")] = "CORRUPTED_MODE_V99"
        }
        assertEquals(GymExperienceMode.BEGINNER, repository.settingsFlow.first().gymExperienceMode)
    }

    /**
     * Verifies [StrengthSeedCatalog.resolveSwapCandidates] exposes curated triceps & close-grip
     * substitutes for Dips in Beginner mode while unlocking broader cross-pattern options only in
     * Advanced mode.
     */
    @Test
    fun resolveSwapCandidates_dipsBeginnerVsAdvancedFiltering() {
        val catalog = StrengthSeedCatalog.defaultExercises()

        val beginnerOptions = StrengthSeedCatalog.resolveSwapCandidates(
            currentExerciseId = DIPS_EXERCISE_ID,
            currentPattern = MovementPattern.VERTICAL_PUSH,
            availableExercises = catalog,
            mode = GymExperienceMode.BEGINNER,
        )
        val beginnerIds = beginnerOptions.curatedSubstitutes.map { it.exerciseId }
        assertTrue(beginnerIds.contains(CABLE_TRICEPS_ID))
        assertTrue(beginnerIds.contains(DB_TRICEPS_ID))
        assertTrue(beginnerIds.contains(ROPE_PUSHDOWN_ID))
        assertTrue(beginnerIds.contains(CLOSE_GRIP_BENCH_ID))
        assertFalse(beginnerIds.contains(DUMBBELL_LATERAL_RAISE_ID))
        assertTrue(beginnerOptions.extendedSubstitutes.isEmpty())

        val advancedOptions = StrengthSeedCatalog.resolveSwapCandidates(
            currentExerciseId = DIPS_EXERCISE_ID,
            currentPattern = MovementPattern.VERTICAL_PUSH,
            availableExercises = catalog,
            mode = GymExperienceMode.ADVANCED,
        )
        val advancedExtendedIds = advancedOptions.extendedSubstitutes.map { it.exerciseId }
        assertTrue(advancedExtendedIds.contains(DUMBBELL_LATERAL_RAISE_ID))
        assertTrue(advancedExtendedIds.contains(BARBELL_BENCH_ID))
        assertTrue(advancedExtendedIds.contains(INCLINE_DB_BENCH_ID))
        assertFalse(advancedExtendedIds.contains(DIPS_EXERCISE_ID))
    }

    /**
     * Verifies Beginner mode excludes unmapped single-joint isolation accessories from compound
     * movement swaps (Squat, OHP, Pull-ups, Face Pulls) while Advanced mode unlocks them in
     * extended substitutes.
     */
    @Test
    fun resolveSwapCandidates_beginnerExcludesNonMappedIsolationAccessories() {
        val squatBeginnerIds = resolveIds(BARBELL_BACK_SQUAT_ID, MovementPattern.SQUAT, GymExperienceMode.BEGINNER, curated = true)
        assertFalse(squatBeginnerIds.contains(STANDING_CALF_RAISE_ID))
        assertFalse(squatBeginnerIds.contains(LEG_EXTENSION_ID))

        val squatAdvancedIds = resolveIds(BARBELL_BACK_SQUAT_ID, MovementPattern.SQUAT, GymExperienceMode.ADVANCED, curated = false)
        assertTrue(squatAdvancedIds.contains(STANDING_CALF_RAISE_ID))
        assertTrue(squatAdvancedIds.contains(LEG_EXTENSION_ID))

        val ohpBeginnerIds = resolveIds(OVERHEAD_BARBELL_PRESS_ID, MovementPattern.VERTICAL_PUSH, GymExperienceMode.BEGINNER, curated = true)
        assertFalse(ohpBeginnerIds.contains(CABLE_TRICEPS_ID))
        assertFalse(ohpBeginnerIds.contains(DUMBBELL_LATERAL_RAISE_ID))

        val facePullIds = resolveIds(FACE_PULLS_ID, MovementPattern.HORIZONTAL_PULL, GymExperienceMode.BEGINNER, curated = true)
        assertFalse(facePullIds.contains(HAMMER_CURL_ID))

        val pullUpsIds = resolveIds(PULL_UPS_ID, MovementPattern.VERTICAL_PULL, GymExperienceMode.BEGINNER, curated = true)
        assertFalse(pullUpsIds.contains(DB_BICEPS_CURL_ID))
    }

    /**
     * Verifies swapping an isolation exercise itself still offers same-pattern isolation substitutes
     * in Beginner mode.
     */
    @Test
    fun resolveSwapCandidates_isolationToIsolationAllowedInBeginnerMode() {
        val isolationIds = resolveIds(CABLE_TRICEPS_ID, MovementPattern.VERTICAL_PUSH, GymExperienceMode.BEGINNER, curated = true)
        assertTrue(isolationIds.contains(DB_TRICEPS_ID))
        assertTrue(isolationIds.contains(ROPE_PUSHDOWN_ID))
    }

    /**
     * Resolves curated or extended substitute IDs from [StrengthSeedCatalog.defaultExercises].
     *
     * @param exerciseId Active slot exercise ID.
     * @param pattern Active slot [MovementPattern].
     * @param mode [GymExperienceMode] under test.
     * @param curated `true` to return curated substitute IDs; `false` for extended substitute IDs.
     * @return List of matching exercise IDs.
     */
    private fun resolveIds(
        exerciseId: String,
        pattern: MovementPattern,
        mode: GymExperienceMode,
        curated: Boolean,
    ): List<String> {
        val options = StrengthSeedCatalog.resolveSwapCandidates(
            currentExerciseId = exerciseId,
            currentPattern = pattern,
            availableExercises = StrengthSeedCatalog.defaultExercises(),
            mode = mode,
        )
        val target = if (curated) options.curatedSubstitutes else options.extendedSubstitutes
        return target.map { it.exerciseId }
    }

    /**
     * Verifies [OfflineFirstStrengthRepository.ensureSeeded] backfills newly added seed exercises
     * on existing devices (`countExercises() > 0`) without overwriting custom exercises or edited
     * master templates.
     */
    @Test
    fun ensureSeeded_backfillsNewAccessoryExercisesOnPopulatedDeviceWithoutWipingEdits() = runTest {
        val fixture = createAppFixture()
        val dao = fixture.database.strengthDao()

        dao.upsertExercises(
            listOf(
                ExerciseEntity(
                    exerciseId = DIPS_EXERCISE_ID,
                    name = "Weighted / Bodyweight Dips",
                    movementPattern = MovementPattern.VERTICAL_PUSH.name,
                    isTimedDefault = false,
                ),
                ExerciseEntity(
                    exerciseId = CUSTOM_EXISTING_ID,
                    name = "Custom Belt Squat",
                    movementPattern = MovementPattern.SQUAT.name,
                    isTimedDefault = false,
                ),
            ),
        )
        dao.upsertTemplates(
            listOf(
                WorkoutTemplateEntity(
                    templateId = CUSTOM_TEMPLATE_ID,
                    sortOrder = 0,
                    title = "User Edited Routine",
                    focusBadge = "Custom",
                    isTimedCircuit = false,
                    workSeconds = 0,
                    transitionSeconds = 0,
                    restSeconds = 90,
                    roundsCount = 1,
                    slotsJson = "[]",
                    isArchived = false,
                ),
            ),
        )

        fixture.strengthRepository.ensureSeeded()

        val allIds = fixture.strengthRepository.exercisesFlow.first().map { it.exerciseId }
        assertTrue(allIds.contains(CABLE_TRICEPS_ID))
        assertTrue(allIds.contains(ROPE_PUSHDOWN_ID))
        assertTrue(allIds.contains(DUMBBELL_LATERAL_RAISE_ID))
        assertTrue(allIds.contains(LYING_LEG_RAISES_ID))
        assertTrue(allIds.contains(CUSTOM_EXISTING_ID))

        val templates = fixture.strengthRepository.templatesFlow.first()
        assertEquals(listOf(CUSTOM_TEMPLATE_ID), templates.map { it.templateId })
    }

    /**
     * Verifies `Lying Leg Raises` is seeded as a reps-based [MovementPattern.CORE] exercise and
     * surfaced automatically as a curated Beginner-mode swap candidate for `Hanging Leg Raises`.
     */
    @Test
    fun resolveSwapCandidates_lyingLegRaisesSurfacedForHangingLegRaisesInBeginnerMode() {
        val catalog = StrengthSeedCatalog.defaultExercises()
        val lyingLegRaises = catalog.first { it.exerciseId == LYING_LEG_RAISES_ID }
        assertEquals("Lying Leg Raises", lyingLegRaises.name)
        assertEquals(MovementPattern.CORE, lyingLegRaises.movementPattern)
        assertFalse(lyingLegRaises.isTimedDefault)

        val curatedCoreSwapIds = resolveIds(
            exerciseId = HANGING_LEG_RAISES_ID,
            pattern = MovementPattern.CORE,
            mode = GymExperienceMode.BEGINNER,
            curated = true,
        )
        assertTrue(curatedCoreSwapIds.contains(LYING_LEG_RAISES_ID))
    }

    /**
     * Verifies [StrengthViewModel.createAndSwapCustomExercise] creates a custom movement in Room,
     * swaps the target slot while preserving set count and updating timed/rep defaults cleanly, and
     * sets `hasStructuralChanges = true`.
     */
    @Test
    fun createAndSwapCustomExercise_persistsAndSwapsActiveSlotPreservingSetCount() {
        val fixture = createAppFixture()
        mountFitApp(fixture)
        awaitCondition { fixture.strengthViewModel.uiState.value.templates.isNotEmpty() }
        fixture.strengthViewModel.startWorkout(StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH)
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession != null }

        val originalDipsGroup = fixture.strengthViewModel.uiState.value.activeSession!!.exerciseGroups[DIPS_GROUP_ORDER]
        assertEquals(DIPS_EXERCISE_ID, originalDipsGroup.exerciseId)
        val originalSetCount = originalDipsGroup.sets.size

        fixture.strengthViewModel.createAndSwapCustomExercise(
            exerciseOrder = DIPS_GROUP_ORDER,
            name = "Timed Weighted Dip Hold",
            movementPattern = MovementPattern.CORE,
            isTimedDefault = true,
        )
        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active?.hasStructuralChanges == true &&
                active.exerciseGroups.getOrNull(DIPS_GROUP_ORDER)?.exerciseName == "Timed Weighted Dip Hold"
        }

        val updatedSession = fixture.strengthViewModel.uiState.value.activeSession!!
        val swappedGroup = updatedSession.exerciseGroups[DIPS_GROUP_ORDER]
        assertTrue(updatedSession.hasStructuralChanges)
        assertEquals(MovementPattern.CORE, swappedGroup.movementPattern)
        assertEquals(originalSetCount, swappedGroup.sets.size)
        assertTrue(swappedGroup.sets.all { it.isTimedSet })
    }

    /**
     * Verifies Settings toggle switches `GymExperienceMode`, Beginner mode shows curated Dips ->
     * Triceps substitutes while hiding Advanced tools, and Advanced mode unlocks `ExercisePickerSheet`
     * search (`Dips -> Cable Triceps Extension`) plus inline `+ Create Custom & Swap`.
     */
    @Test
    fun uiFlow_settingsToggleAndBeginnerVsAdvancedDipsToTricepsSwap() {
        val fixture = createAppFixture()
        mountFitApp(fixture)

        verifyGymModeSettingsTouchTargets()
        verifyBeginnerDipsSwapRestrictions(fixture)
        switchToAdvancedModeAndResumeWorkout(fixture)
        verifyAdvancedLibrarySearchAndCustomSwap(fixture)
    }

    /**
     * Navigates to Settings and asserts both Gym Experience Mode selector buttons are visible and
     * meet the `>= 48.dp` minimum touch height.
     */
    private fun verifyGymModeSettingsTouchTargets() {
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.onNodeWithTag("gym_mode_beginner_button").performScrollTo().assertIsDisplayed()
        val advancedButton = composeRule.onNodeWithTag("gym_mode_advanced_button").performScrollTo()
        advancedButton.assertIsDisplayed()
        val bounds = advancedButton.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected >= 48.dp touch height on gym_mode_advanced_button",
            bounds.bottom - bounds.top >= MIN_TOUCH_TARGET_DP,
        )
    }

    /**
     * Starts Heavy Bench in Beginner mode and verifies Dips surfaces curated Triceps Extension while
     * hiding unmapped lateral raises and Advanced swap controls.
     *
     * @param fixture Integrated test fixture supplying [StrengthViewModel] state.
     */
    private fun verifyBeginnerDipsSwapRestrictions(fixture: TestAppFixture) {
        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.templates.isNotEmpty() }
        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH}")
            .performScrollTo()
            .performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession != null }

        composeRule.onNodeWithTag("swap_exercise_$DIPS_GROUP_ORDER").performScrollTo().performClick()
        composeRule.onNodeWithTag("swap_picker_$DIPS_GROUP_ORDER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("swap_option_${DIPS_GROUP_ORDER}_$CABLE_TRICEPS_ID").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("swap_option_${DIPS_GROUP_ORDER}_$DUMBBELL_LATERAL_RAISE_ID").assertDoesNotExist()
        composeRule.onNodeWithTag("swap_browse_library_$DIPS_GROUP_ORDER").assertDoesNotExist()
        composeRule.onNodeWithTag("swap_toggle_custom_$DIPS_GROUP_ORDER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("swap_exercise_$DIPS_GROUP_ORDER").performScrollTo().performClick()
    }

    /**
     * Backs out of the active workout, toggles [GymExperienceMode.ADVANCED] in Settings, and
     * resumes the active workout on the Strength tab.
     *
     * @param fixture Integrated test fixture supplying [SettingsViewModel] state.
     */
    private fun switchToAdvancedModeAndResumeWorkout(fixture: TestAppFixture) {
        composeRule.onNodeWithTag("active_workout_back_button").performClick()
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.onNodeWithTag("gym_mode_advanced_button").performScrollTo().performClick()
        awaitCondition { fixture.settingsViewModel.uiState.value.settings.gymExperienceMode == GymExperienceMode.ADVANCED }

        composeRule.onNodeWithTag("nav_strength").performClick()
        composeRule.onNodeWithTag("resume_active_workout_button").performScrollTo().performClick()
    }

    /**
     * Verifies Advanced swap tools (`ExercisePickerSheet` search and inline `+ Create Custom & Swap`)
     * execute live swaps while preserving set count and setting `hasStructuralChanges = true`.
     *
     * @param fixture Integrated test fixture supplying [StrengthViewModel] state.
     */
    private fun verifyAdvancedLibrarySearchAndCustomSwap(fixture: TestAppFixture) {
        composeRule.onNodeWithTag("swap_exercise_$DIPS_GROUP_ORDER").performScrollTo().performClick()
        composeRule.onNodeWithTag("swap_browse_library_$DIPS_GROUP_ORDER").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("swap_toggle_custom_$DIPS_GROUP_ORDER").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("swap_browse_library_$DIPS_GROUP_ORDER").performScrollTo().performClick()
        composeRule.onNodeWithTag("exercise_picker_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_picker_search_input").performTextReplacement("Triceps")
        composeRule.onNodeWithTag("exercise_picker_option_$CABLE_TRICEPS_ID").performScrollTo().performClick()

        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active?.hasStructuralChanges == true &&
                active.exerciseGroups.getOrNull(DIPS_GROUP_ORDER)?.exerciseId == CABLE_TRICEPS_ID
        }
        val afterLibrarySwap = fixture.strengthViewModel.uiState.value.activeSession!!
        assertEquals(EXPECTED_DIPS_SETS, afterLibrarySwap.exerciseGroups[DIPS_GROUP_ORDER].sets.size)
        assertTrue(afterLibrarySwap.hasStructuralChanges)

        composeRule.onNodeWithTag("swap_exercise_$DIPS_GROUP_ORDER").performScrollTo().performClick()
        composeRule.onNodeWithTag("swap_toggle_custom_$DIPS_GROUP_ORDER").performScrollTo().performClick()
        composeRule.onNodeWithTag("swap_custom_name_input_$DIPS_GROUP_ORDER")
            .performScrollTo()
            .performTextReplacement("Overhead Cable Rope Extension")
        composeRule.onNodeWithTag("swap_custom_submit_$DIPS_GROUP_ORDER").performScrollTo().performClick()

        awaitCondition {
            fixture.strengthViewModel.uiState.value.activeSession
                ?.exerciseGroups
                ?.getOrNull(DIPS_GROUP_ORDER)
                ?.exerciseName == "Overhead Cable Rope Extension"
        }
        composeRule.onNodeWithText("Overhead Cable Rope Extension").performScrollTo().assertIsDisplayed()
    }

    /**
     * Verifies Issue #46 in default [GymExperienceMode.BEGINNER] mode:
     * 1. Active workout `+ Add Exercise` exposes `+ Create Custom Exercise` with category chips and
     *    appends the created movement to the live session (`hasStructuralChanges = true`).
     * 2. Active workout `⇄ Swap` exposes `+ Create Custom & Swap` in Beginner mode so athletes can
     *    create and swap to a custom movement with a chosen [MovementPattern] category.
     */
    @Test
    fun uiFlow_beginnerModeMidWorkoutAddAndSwapSupportCustomExerciseWithCategory() {
        val fixture = createAppFixture()
        mountFitApp(fixture)

        composeRule.onNodeWithTag("nav_strength").performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.templates.isNotEmpty() }
        composeRule.onNodeWithTag("start_template_${StrengthSeedCatalog.TEMPLATE_HEAVY_BENCH}")
            .performScrollTo()
            .performClick()
        awaitCondition { fixture.strengthViewModel.uiState.value.activeSession != null }

        composeRule.onNodeWithTag("add_exercise_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("exercise_picker_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("exercise_picker_filter_CORE").performScrollTo().performClick()
        composeRule.onNodeWithTag("studio_toggle_custom_exercise_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("custom_exercise_creator_panel").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("custom_exercise_name_input").performTextReplacement(CUSTOM_ADD_EXERCISE_NAME)
        composeRule.onNodeWithTag("create_custom_exercise_submit_button").performScrollTo().performClick()

        awaitCondition {
            val active = fixture.strengthViewModel.uiState.value.activeSession
            active?.hasStructuralChanges == true &&
                active.exerciseGroups.any {
                    it.exerciseName == CUSTOM_ADD_EXERCISE_NAME && it.movementPattern == MovementPattern.CORE
                }
        }
        composeRule.onNodeWithText(CUSTOM_ADD_EXERCISE_NAME).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("swap_exercise_$HANGING_LEG_RAISE_GROUP_ORDER").performScrollTo().performClick()
        composeRule.onNodeWithTag("swap_option_${HANGING_LEG_RAISE_GROUP_ORDER}_$LYING_LEG_RAISES_ID")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("swap_toggle_custom_$HANGING_LEG_RAISE_GROUP_ORDER").performScrollTo().performClick()
        composeRule.onNodeWithTag("swap_custom_name_input_$HANGING_LEG_RAISE_GROUP_ORDER")
            .performScrollTo()
            .performTextReplacement(CUSTOM_SWAP_EXERCISE_NAME)
        composeRule.onNodeWithTag("swap_custom_pattern_${HANGING_LEG_RAISE_GROUP_ORDER}_HINGE")
            .performScrollTo()
            .performClick()
        composeRule.onNodeWithTag("swap_custom_submit_$HANGING_LEG_RAISE_GROUP_ORDER").performScrollTo().performClick()

        awaitCondition {
            val swapped = fixture.strengthViewModel.uiState.value.activeSession
                ?.exerciseGroups
                ?.getOrNull(HANGING_LEG_RAISE_GROUP_ORDER)
            swapped?.exerciseName == CUSTOM_SWAP_EXERCISE_NAME && swapped.movementPattern == MovementPattern.HINGE
        }
        composeRule.onNodeWithText(CUSTOM_SWAP_EXERCISE_NAME).performScrollTo().assertIsDisplayed()
    }

    /**
     * Creates an isolated [DataStore] backed by [tempFolder] for DataStore unit tests.
     */
    private fun createIsolatedDataStore(): DataStore<Preferences> = PreferenceDataStoreFactory.create {
        tempFolder.newFile("settings_${UUID.randomUUID()}.preferences_pb")
    }

    /**
     * Builds an integrated in-memory Room + DataStore + ViewModel fixture for repository and Compose tests.
     */
    private fun createAppFixture(): TestAppFixture {
        val context: Context = ApplicationProvider.getApplicationContext()
        val database = Room.inMemoryDatabaseBuilder(context, FitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        activeDatabase = database
        val settingsRepository = DataStoreSettingsRepository(createIsolatedDataStore())
        val healthManager = HealthConnectManager(GrantedHealthConnectGateway())
        val strengthRepository = OfflineFirstStrengthRepository(
            strengthDao = database.strengthDao(),
            healthConnectGateway = NoOpStrengthGateway(),
            clockMillis = { FIXED_CLOCK_MILLIS },
        )
        val viewModelStore = ViewModelStore()
        activeViewModelStore = viewModelStore
        val provider = ViewModelProvider(
            viewModelStore,
            viewModelFactory {
                initializer {
                    SettingsViewModel(
                        settingsRepository = settingsRepository,
                        healthConnectManager = healthManager,
                    )
                }
                initializer {
                    StrengthViewModel(
                        repository = strengthRepository,
                        hapticCueEmitter = HapticCueEmitter {},
                        tickDelayMillis = 0L,
                        settingsRepository = settingsRepository,
                    )
                }
            },
        )
        val settingsViewModel = provider[SettingsViewModel::class.java]
        val strengthViewModel = provider[StrengthViewModel::class.java]
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return TestAppFixture(
            database = database,
            settingsRepository = settingsRepository,
            strengthRepository = strengthRepository,
            settingsViewModel = settingsViewModel,
            strengthViewModel = strengthViewModel,
        )
    }

    /**
     * Mounts [FitApp] wrapped in [FitTheme] using [fixture]'s ViewModels.
     *
     * @param fixture Integrated test fixture supplying [SettingsViewModel] and [StrengthViewModel].
     */
    private fun mountFitApp(fixture: TestAppFixture) {
        composeRule.setContent {
            FitTheme(darkTheme = false) {
                FitApp(
                    viewModel = fixture.settingsViewModel,
                    onRequestHealthPermissions = {},
                    strengthViewModel = fixture.strengthViewModel,
                )
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * Pumps Compose & Robolectric main-looper frames until [predicate] holds or throws on timeout.
     *
     * @param predicate Condition checked after each looper idle pass.
     */
    private fun awaitCondition(predicate: () -> Boolean) {
        val deadlineNanos = System.nanoTime() + AWAIT_TIMEOUT_NANOS
        while (!predicate()) {
            if (System.nanoTime() > deadlineNanos) {
                throw AssertionError("Timed out waiting for async UI/ViewModel state")
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            Thread.sleep(POLL_INTERVAL_MILLIS)
        }
    }

    /**
     * Container bundling repositories, Room database, and ViewModels under test.
     *
     * @property database In-memory Room [FitDatabase] instance.
     * @property settingsRepository DataStore-backed [SettingsRepository].
     * @property strengthRepository Room-backed [OfflineFirstStrengthRepository].
     * @property settingsViewModel ViewModel managing training and gym-mode preferences.
     * @property strengthViewModel ViewModel managing active workouts, swaps, and custom exercises.
     */
    private data class TestAppFixture(
        val database: FitDatabase,
        val settingsRepository: SettingsRepository,
        val strengthRepository: OfflineFirstStrengthRepository,
        val settingsViewModel: SettingsViewModel,
        val strengthViewModel: StrengthViewModel,
    )

    /**
     * Fake [HealthConnectGateway] reporting all required permissions granted so banners stay hidden.
     */
    private class GrantedHealthConnectGateway : HealthConnectGateway {
        override fun checkAvailability(): HealthConnectAvailability = HealthConnectAvailability.AVAILABLE

        override suspend fun getGrantedPermissions(): Set<String> = HealthConnectPermissions.REQUIRED_PERMISSIONS
    }

    /**
     * No-op [HealthConnectStrengthGateway] avoiding real Health Connect writes in Robolectric tests.
     */
    private class NoOpStrengthGateway : HealthConnectStrengthGateway {
        override suspend fun writeCompletedStrengthSession(
            clientRecordId: String,
            title: String,
            startTimeEpochMillis: Long,
            endTimeEpochMillis: Long,
            notes: String,
        ): String = clientRecordId

        override suspend fun deleteStrengthSession(clientRecordId: String) = Unit
    }

    /**
     * Canonical fixture IDs and deterministic timeouts used across [ExtendedExerciseSubstitutionAndGymModeTest].
     */
    private companion object {
        private const val DIPS_EXERCISE_ID = "weighted_bodyweight_dips"
        private const val CABLE_TRICEPS_ID = "cable_triceps_extension"
        private const val DB_TRICEPS_ID = "dumbbell_triceps_extension"
        private const val ROPE_PUSHDOWN_ID = "triceps_rope_pushdown"
        private const val CLOSE_GRIP_BENCH_ID = "close_grip_bench_press"
        private const val BARBELL_BENCH_ID = "barbell_bench_press"
        private const val INCLINE_DB_BENCH_ID = "incline_dumbbell_bench_press"
        private const val DUMBBELL_LATERAL_RAISE_ID = "dumbbell_lateral_raise"
        private const val BARBELL_BACK_SQUAT_ID = "barbell_back_squat"
        private const val STANDING_CALF_RAISE_ID = "standing_calf_raise"
        private const val LEG_EXTENSION_ID = "leg_extension"
        private const val OVERHEAD_BARBELL_PRESS_ID = "overhead_barbell_press"
        private const val FACE_PULLS_ID = "face_pulls"
        private const val HAMMER_CURL_ID = "hammer_curl"
        private const val PULL_UPS_ID = "pull_ups_negatives"
        private const val DB_BICEPS_CURL_ID = "dumbbell_biceps_curl"
        private const val HANGING_LEG_RAISES_ID = "hanging_leg_raises"
        private const val LYING_LEG_RAISES_ID = "lying_leg_raises"
        private const val CUSTOM_EXISTING_ID = "custom_belt_squat"
        private const val CUSTOM_TEMPLATE_ID = "custom_template_1"
        private const val CUSTOM_ADD_EXERCISE_NAME = "Decline Reverse Crunch"
        private const val CUSTOM_SWAP_EXERCISE_NAME = "Garhammer Raise"
        private const val DIPS_GROUP_ORDER = 3
        private const val HANGING_LEG_RAISE_GROUP_ORDER = 4
        private const val EXPECTED_DIPS_SETS = 3
        private const val FIXED_CLOCK_MILLIS = 1_795_640_000_000L
        private const val AWAIT_TIMEOUT_NANOS = 10_000_000_000L
        private const val POLL_INTERVAL_MILLIS = 10L
        private val MIN_TOUCH_TARGET_DP = 48.dp
    }
}
