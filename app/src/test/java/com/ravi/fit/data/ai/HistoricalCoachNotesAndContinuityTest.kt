package com.ravi.fit.data.ai

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.domain.aerobic.AnalyzedRun
import com.ravi.fit.domain.aerobic.BaseBuilderProgress
import com.ravi.fit.domain.aerobic.RunTag
import com.ravi.fit.domain.aerobic.ZoneBreakdown
import com.ravi.fit.domain.coach.ApiKeySource
import com.ravi.fit.domain.coach.ApiKeyVaultStatus
import com.ravi.fit.domain.coach.CoachChatMessage
import com.ravi.fit.domain.coach.CoachRole
import com.ravi.fit.domain.coach.CoachingCueKeys
import com.ravi.fit.domain.coach.ExerciseCoachNote
import com.ravi.fit.domain.coach.RunCoachContext
import com.ravi.fit.domain.coach.StrengthCoachContext
import com.ravi.fit.domain.coach.StrengthExerciseCoachSummary
import com.ravi.fit.domain.coach.StrengthSetCoachSummary
import com.ravi.fit.domain.coach.StructuredCoachJsonCodec
import com.ravi.fit.ui.coach.CoachUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit and Room persistence tests for Issue #47 verifying:
 * - Past run Gemini coaching continuity across Health Connect `sessionId` re-syncs (alias + timestamp fallback).
 * - Per-exercise historical Coach note extraction, deduplication, and bounded history persistence.
 * - Workout-card Coach takeaway snippet extraction across structured debriefs and follow-up turns.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HistoricalCoachNotesAndContinuityTest {

    private lateinit var database: FitDatabase
    private var currentClockMillis: Long = BASE_EPOCH_MILLIS

    /**
     * Initializes a fresh in-memory [FitDatabase] before each test.
     */
    @Before
    fun setUp() {
        currentClockMillis = BASE_EPOCH_MILLIS
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            FitDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    /**
     * Closes the in-memory [FitDatabase] after each test.
     */
    @After
    fun tearDown() {
        database.close()
    }

    /**
     * Verifies that a run coached under an original Health Connect `sessionId` remains resolvable
     * on `RunDetailScreen` and `RunsScreen` when Health Connect re-syncs the run under a new
     * `sessionId` within the `±5 min` start-timestamp window, while unrelated runs do not match.
     */
    @Test
    fun pastRunCoachThread_resolvesViaTimestampFallbackAfterHealthConnectResync() = runBlocking {
        val debriefJson = """
            {
              "headline": "Strong Zone 2 discipline with minimal late cardiac drift.",
              "whatWentWell": ["Held 136 BPM average across 38 minutes."],
              "diagnosis": ["Slight pace dip on Km 5."]
            }
        """.trimIndent()
        val capturedRequestBodies = mutableListOf<String>()
        val repository = createRepository(replyText = debriefJson, capturedBodies = capturedRequestBodies)

        val originalRun = buildSampleRun(
            sessionId = "hc-original-run-1",
            startTimeEpochMillis = RUN_START_MILLIS,
        )
        val originalContext = buildRunCoachContext(originalRun)
        val firstResult = repository.sendCoachPrompt(context = originalContext)
        assertTrue(firstResult is GeminiCoachResult.Success)

        val threads = repository.observeThreadsByWorkoutKey().first()
        val cues = repository.observeCoachingCues().first()
        val runMeta = cues
            .filter { it.category == CoachingCueKeys.CATEGORY_RUN_THREAD_META }
            .mapNotNull { StructuredCoachJsonCodec.decodeRunThreadMetadata(it.payloadJson) }
        val coachUiState = CoachUiState(
            threadsByWorkoutKey = threads,
            runThreadMetadata = runMeta,
        )

        val resyncedRun = buildSampleRun(
            sessionId = "hc-resynced-run-999",
            startTimeEpochMillis = RUN_START_MILLIS + RESYNC_TIMESTAMP_OFFSET_MILLIS,
        )
        val unrelatedRun = buildSampleRun(
            sessionId = "hc-later-run-2",
            startTimeEpochMillis = RUN_START_MILLIS + UNRELATED_RUN_OFFSET_MILLIS,
        )

        val resolvedMessages = coachUiState.messagesFor(buildRunCoachContext(resyncedRun))
        assertEquals(2, resolvedMessages.size)
        assertEquals(
            "Strong Zone 2 discipline with minimal late cardiac drift.",
            coachUiState.runCoachSnippetFor(resyncedRun),
        )
        assertTrue(coachUiState.messagesFor(buildRunCoachContext(unrelatedRun)).isEmpty())
        assertNull(coachUiState.runCoachSnippetFor(unrelatedRun))

        // Follow-up prompt on the re-synced run must include the original thread in conversationHistory.
        currentClockMillis += 60_000L
        repository.sendCoachPrompt(
            context = buildRunCoachContext(resyncedRun),
            userPrompt = "Should I cap HR at 140 next time?",
        )
        assertTrue(capturedRequestBodies.last().contains("Strong Zone 2 discipline"))

        // Clearing the re-synced run thread must clear both original and new keys.
        repository.clearWorkoutThread(buildRunCoachContext(resyncedRun))
        assertTrue(repository.observeThreadsByWorkoutKey().first().isEmpty())
    }

    /**
     * Verifies that strength Coach debriefs persist explicit `exerciseNotes` and also infer notes
     * from diagnosis bullets mentioning a performed exercise, while deduplicating and capping
     * history per exercise to [CoachingCueKeys.MAX_HISTORICAL_NOTES_PER_EXERCISE].
     */
    @Test
    fun strengthDebrief_persistsExplicitAndInferredExerciseNotesWithBoundedHistory() = runBlocking {
        val strengthDebriefJson = """
            {
              "headline": "Solid squatting session; keep RIR 2 on top sets.",
              "whatWentWell": ["Clean bar speed on Barbell Squat top set."],
              "diagnosis": ["Assisted Pull-ups drifted to RIR 0 on Set 3 — hold counterweight steady next week."],
              "exerciseNotes": [
                {"exerciseId": "barbell_squat", "note": "Keep 185 lb × 5 until RIR stays >= 2."}
              ]
            }
        """.trimIndent()
        val repository = createRepository(replyText = strengthDebriefJson)
        val strengthContext = StrengthCoachContext(
            sessionId = "strength-session-1",
            templateTitle = "Heavy Squat Based",
            durationSeconds = 2_700L,
            exercises = listOf(
                StrengthExerciseCoachSummary(
                    exerciseName = "Barbell Squat",
                    movementPattern = "Squat",
                    sets = listOf(
                        StrengthSetCoachSummary(1, "Top", 185.0, 5, rir = 2, estimatedOneRepMaxLbs = 215.8),
                    ),
                    exerciseId = "barbell_squat",
                ),
                StrengthExerciseCoachSummary(
                    exerciseName = "Assisted Pull-ups",
                    movementPattern = "Vertical Pull",
                    sets = listOf(
                        StrengthSetCoachSummary(1, "Working", 40.0, 8, rir = 0),
                    ),
                    exerciseId = "assisted_pull_ups",
                ),
            ),
            sourceTemplateId = "heavy_squat",
        )

        val result = repository.sendCoachPrompt(context = strengthContext)
        assertTrue(result is GeminiCoachResult.Success)

        // Add additional historical notes + a duplicate to verify deduplication and 5-note cap.
        for (i in 1..6) {
            currentClockMillis += 1_000L
            repository.saveExerciseCoachNote(
                ExerciseCoachNote(
                    exerciseId = "barbell_squat",
                    note = "Historical squat cue #$i",
                    sourceWorkoutKey = "strength:session-$i",
                    createdAtEpochMillis = currentClockMillis,
                ),
            )
        }
        repository.saveExerciseCoachNote(
            ExerciseCoachNote(
                exerciseId = "barbell_squat",
                note = "historical squat cue #6",
                sourceWorkoutKey = "strength:session-dup",
                createdAtEpochMillis = currentClockMillis + 500L,
            ),
        )

        val cues = repository.observeCoachingCues().first()
        val squatEntity = cues.first { it.cueKey == CoachingCueKeys.exerciseNotesKey("barbell_squat") }
        val squatNotes = StructuredCoachJsonCodec.decodeExerciseCoachNotes(squatEntity.payloadJson)
        assertEquals(CoachingCueKeys.MAX_HISTORICAL_NOTES_PER_EXERCISE, squatNotes.size)
        assertEquals("historical squat cue #6", squatNotes.first().note)

        val pullupEntity = cues.first { it.cueKey == CoachingCueKeys.exerciseNotesKey("assisted_pull_ups") }
        val pullupNotes = StructuredCoachJsonCodec.decodeExerciseCoachNotes(pullupEntity.payloadJson)
        assertEquals(1, pullupNotes.size)
        assertTrue(pullupNotes.first().note.contains("Assisted Pull-ups drifted to RIR 0"))
    }

    /**
     * Verifies [StructuredCoachJsonCodec.extractCoachSnippet] prefers debrief headlines, skips
     * generic `"Workout Analysis"`, and cleans markdown prefixes on conversational replies.
     */
    @Test
    fun extractCoachSnippet_handlesDebriefAndPlainFollowUpTurns() {
        val debriefMessages = listOf(
            CoachChatMessage(1L, CoachRole.USER, "Analyze this workout", 100L),
            CoachChatMessage(
                2L,
                CoachRole.MODEL,
                """{"headline":"Controlled Z2 run with 94% running durability.","whatWentWell":["Steady cadence"]}""",
                101L,
            ),
        )
        assertEquals(
            "Controlled Z2 run with 94% running durability.",
            StructuredCoachJsonCodec.extractCoachSnippet(debriefMessages),
        )

        val followUpOnly = listOf(
            CoachChatMessage(1L, CoachRole.USER, "How did Km 4 look?", 100L),
            CoachChatMessage(
                2L,
                CoachRole.MODEL,
                """{"replyMarkdown":"- **Km 4:** Heart rate stayed at 138 BPM.\nSecond line."}""",
                101L,
            ),
        )
        assertEquals(
            "Km 4: Heart rate stayed at 138 BPM.",
            StructuredCoachJsonCodec.extractCoachSnippet(followUpOnly),
        )
    }

    /**
     * Builds an [OfflineFirstCoachRepository] wired to the in-memory [database] and a stubbed
     * Gemini HTTP transport returning [replyText].
     *
     * @param replyText Assistant reply payload returned by the stubbed Gemini API response.
     * @param capturedBodies Optional list collecting serialized HTTP request bodies.
     */
    private fun createRepository(
        replyText: String,
        capturedBodies: MutableList<String> = mutableListOf(),
    ): OfflineFirstCoachRepository {
        val responseBody = JSONObject()
            .put(
                "candidates",
                JSONArray().put(
                    JSONObject().put(
                        "content",
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", replyText)),
                        ),
                    ),
                ),
            )
            .toString()
        val transport = object : CoachHttpTransport {
            override suspend fun postGenerateContent(
                endpointUrl: String,
                apiKey: String,
                requestJsonBody: String,
            ): Pair<Int, String> {
                capturedBodies.add(requestJsonBody)
                return HTTP_OK to responseBody
            }
        }
        val vault = object : ApiKeyVault {
            override val statusFlow: StateFlow<ApiKeyVaultStatus> = MutableStateFlow(
                ApiKeyVaultStatus(source = ApiKeySource.ENCRYPTED_ON_DEVICE, maskedTail = "••••TEST"),
            )

            override fun resolveActiveApiKey(): String = "test-gemini-key"

            override fun saveUserApiKey(rawApiKey: String) {}

            override fun clearUserApiKey() {}
        }
        val client = GeminiCoachClient(
            apiKeyVault = vault,
            transport = transport,
        )
        return OfflineFirstCoachRepository(
            coachMessageDao = database.coachMessageDao(),
            geminiCoachClient = client,
            clockMillis = { currentClockMillis },
            coachingCueDao = database.coachingCueDao(),
        )
    }

    /**
     * Constructs a deterministic [AnalyzedRun] fixture for continuity tests.
     *
     * @param sessionId Health Connect session identifier.
     * @param startTimeEpochMillis Run start timestamp in UTC epoch milliseconds.
     */
    private fun buildSampleRun(
        sessionId: String,
        startTimeEpochMillis: Long,
    ): AnalyzedRun = AnalyzedRun(
        sessionId = sessionId,
        displayTitle = "Morning Aerobic Run",
        startTimeEpochMillis = startTimeEpochMillis,
        durationSeconds = 2_280L,
        distanceMeters = 5_400.0,
        avgPaceSecondsPerKm = 422,
        avgHeartRateBpm = 136,
        maxHeartRateBpm = 144,
        zoneBreakdown = ZoneBreakdown(180L, 1_980L, 120L),
        efficiencyFactor = 1.05,
        cardiacDrift = null,
        longestContinuousZone2Seconds = 1_800L,
        runTag = RunTag.EASY_Z2,
        notes = "",
    )

    /**
     * Wraps [run] in a [RunCoachContext] fixture.
     *
     * @param run Target [AnalyzedRun] to wrap.
     */
    private fun buildRunCoachContext(run: AnalyzedRun): RunCoachContext = RunCoachContext(
        run = run,
        zone2FloorBpm = 126,
        zone2CeilingBpm = 144,
        runningStage = RunningStage.BASE_BUILDER_60M,
        baseBuilderProgress = BaseBuilderProgress(
            longestZone2Minutes = 30,
            suggestedNextLongRunMinutes = 34,
            milestoneTargetMinutes = 60,
        ),
    )

    private companion object {
        private const val HTTP_OK: Int = 200
        private const val BASE_EPOCH_MILLIS: Long = 1_795_600_000_000L
        private const val RUN_START_MILLIS: Long = 1_795_530_600_000L
        private const val RESYNC_TIMESTAMP_OFFSET_MILLIS: Long = 90_000L
        private const val UNRELATED_RUN_OFFSET_MILLIS: Long = 7_200_000L
    }
}
