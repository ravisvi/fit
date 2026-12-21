package com.ravi.fit.data.sync

import com.ravi.fit.data.local.CoachMessageEntity
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.data.local.ExerciseEntity
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.local.SessionSetEntity
import com.ravi.fit.data.local.WorkoutSessionEntity
import com.ravi.fit.data.local.WorkoutTemplateEntity
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.coach.GeminiCoachModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [FirestoreSyncPaths], [FirestoreSyncRecord], and [RoomSyncMapper].
 */
class RoomSyncMapperTest {

    @Test
    fun runAnnotation_roundTripPreservesAllFields() {
        val original = RunAnnotationEntity(
            sessionId = "hc-run-123",
            runTagName = "ZONE_2_EASY",
            notes = "Felt smooth through km 6",
            updatedAtEpochMillis = 1_734_000_000_000L,
        )

        val map = RoomSyncMapper.toMap(original)
        assertNoSecretKeys(map)
        val restored = RoomSyncMapper.runAnnotationFromMap(map)

        assertEquals(original, restored)
        val envelope = RoomSyncMapper.toSyncRecord(original)
        assertEquals("hc-run-123", envelope.docId)
        assertEquals(original.updatedAtEpochMillis, envelope.updatedAtEpochMillis)
        assertFalse(envelope.isDeleted)
    }

    @Test
    fun coachMessage_roundTripPreservesAllFields_andDocIdIsIndependentOfLocalPk() {
        val original = CoachMessageEntity(
            id = 42L,
            workoutKey = "run:hc-run-123",
            workoutKind = "RUN",
            role = "MODEL",
            content = "Cardiac drift stayed at 3.1%. Keep Zone 2 steady.",
            createdAtEpochMillis = 1_734_000_010_000L,
        )

        val map = RoomSyncMapper.toMap(original)
        assertNoSecretKeys(map)
        val restored = RoomSyncMapper.coachMessageFromMap(map)
        assertEquals(original, restored)

        val envelope = RoomSyncMapper.toSyncRecord(original)
        assertTrue(envelope.docId.startsWith("msg_"))
        assertFalse(envelope.docId.contains("/"))
        assertEquals(original.createdAtEpochMillis, envelope.updatedAtEpochMillis)

        // Same logical message with a different local SQLite PK must yield the identical docId.
        val differentLocalPk = original.copy(id = 1L)
        assertEquals(envelope.docId, RoomSyncMapper.toSyncRecord(differentLocalPk).docId)

        // Distinct workout with the same local SQLite PK must yield a distinct docId.
        val otherDeviceSamePk = original.copy(id = 42L, workoutKey = "strength:sess-other")
        assertFalse(envelope.docId == RoomSyncMapper.toSyncRecord(otherDeviceSamePk).docId)

        // Omitting local PK in map safely defaults to 0L.
        val withoutPk = RoomSyncMapper.coachMessageFromMap(map - "id")
        assertEquals(0L, withoutPk.id)
    }

    @Test
    fun exercise_roundTripPreservesAllFields() {
        val original = ExerciseEntity(
            exerciseId = "barbell_squat",
            name = "Barbell Back Squat",
            movementPattern = "SQUAT",
            isTimedDefault = false,
        )

        val map = RoomSyncMapper.toMap(original)
        assertNoSecretKeys(map)
        val restored = RoomSyncMapper.exerciseFromMap(map)

        assertEquals(original, restored)
        val envelope = RoomSyncMapper.toSyncRecord(original, updatedAtEpochMillis = 1_734_000_020_000L)
        assertEquals("barbell_squat", envelope.docId)
        assertEquals(1_734_000_020_000L, envelope.updatedAtEpochMillis)
    }

    @Test
    fun workoutTemplate_roundTripPreservesAllFields() {
        val original = WorkoutTemplateEntity(
            templateId = "heavy_bench",
            sortOrder = 2,
            title = "Heavy Bench",
            focusBadge = "Upper Push",
            isTimedCircuit = false,
            workSeconds = 0,
            transitionSeconds = 0,
            restSeconds = 150,
            roundsCount = 1,
            slotsJson = """[{"exerciseId":"barbell_bench_press","sets":4}]""",
            isArchived = true,
        )

        val map = RoomSyncMapper.toMap(original)
        assertNoSecretKeys(map)
        val restored = RoomSyncMapper.workoutTemplateFromMap(map)

        assertEquals(original, restored)
        val envelope = RoomSyncMapper.toSyncRecord(original, updatedAtEpochMillis = 1_734_000_030_000L)
        assertEquals("heavy_bench", envelope.docId)
    }

    @Test
    fun workoutSession_roundTripPreservesAllFieldsIncludingNulls() {
        val completed = WorkoutSessionEntity(
            sessionId = "sess-001",
            sourceTemplateId = "heavy_squat",
            title = "Heavy Squat",
            isTimedCircuit = false,
            workSeconds = 0,
            transitionSeconds = 0,
            restSeconds = 180,
            status = "COMPLETED",
            startedAtEpochMillis = 1_734_000_040_000L,
            completedAtEpochMillis = 1_734_003_640_000L,
            hasStructuralChanges = true,
            healthConnectSessionId = "hc-strength-99",
            notes = "Solid bracing on top set",
            isSessionOnlyTailoring = true,
        )
        val activeWithNulls = completed.copy(
            sessionId = "sess-002",
            status = "ACTIVE",
            completedAtEpochMillis = null,
            healthConnectSessionId = null,
            isSessionOnlyTailoring = false,
        )

        listOf(completed, activeWithNulls).forEach { entity ->
            val map = RoomSyncMapper.toMap(entity)
            assertNoSecretKeys(map)
            assertEquals(entity, RoomSyncMapper.workoutSessionFromMap(map))
        }

        val activeEnvelope = RoomSyncMapper.toSyncRecord(activeWithNulls)
        assertEquals(activeWithNulls.startedAtEpochMillis, activeEnvelope.updatedAtEpochMillis)
        val completedEnvelope = RoomSyncMapper.toSyncRecord(completed)
        assertEquals(completed.completedAtEpochMillis, completedEnvelope.updatedAtEpochMillis)
    }

    @Test
    fun sessionSet_roundTripPreservesAllFieldsIncludingNullables() {
        val loggedSet = SessionSetEntity(
            setId = 101L,
            sessionId = "sess-001",
            exerciseOrder = 0,
            exerciseId = "barbell_squat",
            exerciseName = "Barbell Back Squat",
            movementPattern = "SQUAT",
            setNumber = 1,
            setType = "TOP",
            weightLbs = 225.5,
            repsOrSeconds = 5,
            isTimedSet = false,
            rir = 2,
            isCompleted = true,
            completedAtEpochMillis = 1_734_000_500_000L,
            targetRir = 2,
        )
        val unloggedSet = loggedSet.copy(
            setId = 102L,
            setType = "WORKING",
            rir = null,
            isCompleted = false,
            completedAtEpochMillis = null,
            targetRir = null,
        )

        listOf(loggedSet, unloggedSet).forEach { entity ->
            val map = RoomSyncMapper.toMap(entity)
            assertNoSecretKeys(map)
            assertEquals(entity, RoomSyncMapper.sessionSetFromMap(map))
        }

        val unloggedEnvelope = RoomSyncMapper.toSyncRecord(
            entity = unloggedSet,
            fallbackUpdatedAtEpochMillis = 1_734_000_600_000L,
        )
        assertTrue(unloggedEnvelope.docId.startsWith("set_"))
        assertFalse(unloggedEnvelope.docId.contains("/"))
        assertEquals(1_734_000_600_000L, unloggedEnvelope.updatedAtEpochMillis)

        // Same logical set with a different local SQLite PK must yield the identical docId.
        val differentLocalPk = unloggedSet.copy(setId = 1L)
        assertEquals(
            unloggedEnvelope.docId,
            RoomSyncMapper.toSyncRecord(differentLocalPk, fallbackUpdatedAtEpochMillis = 1_734_000_600_000L).docId,
        )

        // Different session with the exact same local SQLite PK must yield a distinct docId.
        val otherDeviceSamePk = unloggedSet.copy(setId = 102L, sessionId = "sess-other")
        assertFalse(
            unloggedEnvelope.docId ==
                RoomSyncMapper.toSyncRecord(otherDeviceSamePk, fallbackUpdatedAtEpochMillis = 1_734_000_600_000L).docId,
        )

        // Omitting local PK in map safely defaults to 0L.
        val withoutPk = RoomSyncMapper.sessionSetFromMap(RoomSyncMapper.toMap(unloggedSet) - "setId")
        assertEquals(0L, withoutPk.setId)
    }

    @Test
    fun coachingCue_roundTripPreservesAllFields() {
        val original = CoachingCueEntity(
            cueKey = "strength_focus:heavy_squat",
            category = "STRENGTH_FOCUS",
            payloadJson = """{"summary":"Keep chest tall out of the hole"}""",
            sourceWorkoutKey = "strength:sess-001",
            updatedAtEpochMillis = 1_734_003_700_000L,
            expiresAtEpochMillis = 1_734_608_500_000L,
            isDismissed = true,
        )

        val map = RoomSyncMapper.toMap(original)
        assertNoSecretKeys(map)
        val restored = RoomSyncMapper.coachingCueFromMap(map)

        assertEquals(original, restored)
        val envelope = RoomSyncMapper.toSyncRecord(original)
        assertEquals("strength_focus:heavy_squat", envelope.docId)
    }

    @Test
    fun userSettings_roundTripPreservesAllEightPreferences() {
        val original = UserSettings(
            zone2FloorBpm = 130,
            zone2CeilingBpm = 150,
            weeklyGoalSessions = 5,
            runningStage = RunningStage.NRC_PLAN_LOG,
            coachModel = GeminiCoachModel.GEMINI_2_5_FLASH,
            athleteProfileSummary = "Training for a fall half marathon with 2 heavy lifts/week.",
            timerFiveSecondAudioCueEnabled = true,
            gymExperienceMode = GymExperienceMode.ADVANCED,
        )

        val map = RoomSyncMapper.toMap(original)
        assertEquals(8, map.size)
        assertNoSecretKeys(map)

        val restored = RoomSyncMapper.userSettingsFromMap(map)
        assertEquals(original, restored)

        val envelope = RoomSyncMapper.toSyncRecord(original, updatedAtEpochMillis = 1_734_004_000_000L)
        assertEquals(FirestoreSyncPaths.USER_SETTINGS_DOC_ID, envelope.docId)
    }

    @Test
    fun userSettings_fromMapSanitizesInvalidBoundsAndUnknownEnums() {
        val raw = mapOf<String, Any?>(
            RoomSyncMapper.KEY_ZONE2_FLOOR_BPM to 50L,
            RoomSyncMapper.KEY_ZONE2_CEILING_BPM to 55L,
            RoomSyncMapper.KEY_WEEKLY_GOAL_SESSIONS to 99L,
            RoomSyncMapper.KEY_RUNNING_STAGE to "UNKNOWN_STAGE",
            RoomSyncMapper.KEY_COACH_MODEL to "UNKNOWN_MODEL",
            RoomSyncMapper.KEY_ATHLETE_PROFILE_SUMMARY to "   ",
            RoomSyncMapper.KEY_TIMER_FIVE_SECOND_AUDIO_CUE_ENABLED to false,
            RoomSyncMapper.KEY_GYM_EXPERIENCE_MODE to "UNKNOWN_MODE",
        )

        val sanitized = RoomSyncMapper.userSettingsFromMap(raw)
        assertEquals(UserSettings.MIN_BPM, sanitized.zone2FloorBpm)
        assertEquals(UserSettings.MIN_BPM + UserSettings.MIN_ZONE_GAP_BPM, sanitized.zone2CeilingBpm)
        assertEquals(UserSettings.MAX_WEEKLY_GOAL, sanitized.weeklyGoalSessions)
        assertEquals(RunningStage.BASE_BUILDER_60M, sanitized.runningStage)
        assertEquals(GeminiCoachModel.GEMINI_2_5_PRO, sanitized.coachModel)
        assertEquals(GymExperienceMode.BEGINNER, sanitized.gymExperienceMode)
    }

    @Test
    fun syncEnvelope_roundTripAndTombstone() {
        val record = FirestoreSyncRecord(
            docId = "hc-run-999",
            updatedAtEpochMillis = 1_734_005_000_000L,
            isDeleted = true,
            payload = mapOf("sessionId" to "hc-run-999"),
        )

        val rawEnvelope = record.toEnvelopeMap()
        val restored = FirestoreSyncRecord.fromEnvelopeMap(rawEnvelope)

        assertEquals(record, restored)
        assertTrue(restored.isDeleted)
    }

    @Test
    fun syncPaths_buildsUserScopedPathsAndRejectsInvalidUid() {
        assertEquals("/users/uid_123", FirestoreSyncPaths.userRootPath("uid_123"))
        assertEquals(
            "/users/uid_123/workout_sessions",
            FirestoreSyncPaths.collectionPath("uid_123", SyncCollection.WORKOUT_SESSIONS),
        )
        assertEquals(
            "/users/uid_123/user_settings/preferences",
            FirestoreSyncPaths.documentPath(
                "uid_123",
                SyncCollection.USER_SETTINGS,
                FirestoreSyncPaths.USER_SETTINGS_DOC_ID,
            ),
        )
        assertEquals(8, SyncCollection.entries.size)

        val invalidUids = listOf("", "   ", "uid/with/slash")
        invalidUids.forEach { badUid ->
            val threw = runCatching { FirestoreSyncPaths.userRootPath(badUid) }.isFailure
            assertTrue("Expected failure for invalid uid '$badUid'", threw)
        }
    }

    @Test
    fun secretGuard_rejectsAllKnownSecretKeyVariants() {
        val forbiddenKeys = listOf(
            "gemini_api_key",
            "apiKey",
            "api_key",
            "github_pat",
            "github_token",
            "access_token",
            "secret",
            "password",
            "credential",
            "keystore_alias",
            "private_key",
            "auth_token",
        )

        forbiddenKeys.forEach { key ->
            val threw = runCatching {
                RoomSyncMapper.requireNoSecretKeys(mapOf(key to "redacted-test-value"))
            }.isFailure
            assertTrue("Expected secret guard to reject key '$key'", threw)

            val envelopeThrew = runCatching {
                FirestoreSyncRecord(
                    docId = "doc-1",
                    updatedAtEpochMillis = 1L,
                    payload = mapOf(key to "redacted-test-value"),
                )
            }.isFailure
            assertTrue("Expected FirestoreSyncRecord to reject key '$key'", envelopeThrew)
        }
    }

    private fun assertNoSecretKeys(map: Map<String, Any?>) {
        map.keys.forEach { key ->
            assertFalse(
                "Unexpected secret-like key '$key' in mapped sync payload",
                RoomSyncMapper.isForbiddenSecretKey(key),
            )
        }
    }
}
