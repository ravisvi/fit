package com.ravi.fit.data.backup

import com.ravi.fit.data.local.CoachMessageEntity
import com.ravi.fit.data.local.CoachingCueEntity
import com.ravi.fit.data.local.ExerciseEntity
import com.ravi.fit.data.local.FitDatabase
import com.ravi.fit.data.local.RunAnnotationEntity
import com.ravi.fit.data.local.SessionSetEntity
import com.ravi.fit.data.local.WorkoutSessionEntity
import com.ravi.fit.data.local.WorkoutTemplateEntity
import com.ravi.fit.data.settings.GymExperienceMode
import com.ravi.fit.data.settings.RunningStage
import com.ravi.fit.data.settings.UserSettings
import com.ravi.fit.domain.coach.GeminiCoachModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests verifying [BackupJsonCodec] round-trips for all 7 Room tables and 8 settings,
 * strict rejection of unsupported versions and trailing garbage, and safe `opt*` defaults.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupJsonCodecTest {

    /**
     * Verifies outer envelope encode/decode preserves metadata, KDF params, and raw byte arrays.
     */
    @Test
    fun encodeAndDecodeEnvelope_roundTripsVerbatim() {
        val envelope = BackupEnvelope(
            roomSchemaVersion = FitDatabase.SCHEMA_VERSION,
            exportedAtEpochMillis = 1_735_000_000_000L,
            encrypted = EncryptedBackupPayload(
                kdf = BackupCrypto.KDF_ALGORITHM,
                kdfIterations = BackupCrypto.DEFAULT_KDF_ITERATIONS,
                salt = ByteArray(BackupCrypto.SALT_LENGTH_BYTES) { it.toByte() },
                iv = ByteArray(BackupCrypto.IV_LENGTH_BYTES) { (it + 16).toByte() },
                ciphertext = byteArrayOf(1, 2, 3, 4, 5, 6),
            ),
        )

        val json = BackupJsonCodec.encodeEnvelope(envelope)
        val decoded = BackupJsonCodec.decodeEnvelope(json)

        assertEquals(envelope, decoded)
    }

    /**
     * Verifies full payload encode/decode round-trips all 7 Room tables and all 8 settings,
     * preserving explicit primary keys and nullable values.
     */
    @Test
    fun encodeAndDecodePayload_roundTripsAllTablesAndSettings() {
        val settings = UserSettings(
            zone2FloorBpm = 128,
            zone2CeilingBpm = 146,
            weeklyGoalSessions = 5,
            runningStage = RunningStage.NRC_PLAN_LOG,
            coachModel = GeminiCoachModel.GEMINI_2_5_FLASH,
            athleteProfileSummary = "Training for a fall half marathon",
            timerFiveSecondAudioCueEnabled = true,
            gymExperienceMode = GymExperienceMode.ADVANCED,
        )
        val tables = BackupTables(
            runAnnotations = listOf(
                RunAnnotationEntity(
                    sessionId = "hc-run-1",
                    runTagName = "EASY_Z2",
                    notes = "Smooth cadence",
                    updatedAtEpochMillis = 1_735_000_001_000L,
                ),
            ),
            coachMessages = listOf(
                CoachMessageEntity(
                    id = 42L,
                    workoutKey = "run:hc-run-1",
                    workoutKind = "RUN",
                    role = "MODEL",
                    content = "Nice aerobic control.",
                    createdAtEpochMillis = 1_735_000_002_000L,
                ),
            ),
            exercises = listOf(
                ExerciseEntity(
                    exerciseId = "custom_landmine_press",
                    name = "Landmine Press",
                    movementPattern = "HORIZONTAL_PUSH",
                    isTimedDefault = false,
                ),
            ),
            workoutTemplates = listOf(
                WorkoutTemplateEntity(
                    templateId = "upper_a",
                    sortOrder = 1,
                    title = "Upper A",
                    focusBadge = "Push/Pull",
                    isTimedCircuit = false,
                    workSeconds = 0,
                    transitionSeconds = 0,
                    restSeconds = 120,
                    roundsCount = 1,
                    slotsJson = "[]",
                    isArchived = true,
                ),
            ),
            workoutSessions = listOf(
                WorkoutSessionEntity(
                    sessionId = "session-1",
                    sourceTemplateId = "upper_a",
                    title = "Upper A",
                    isTimedCircuit = false,
                    workSeconds = 0,
                    transitionSeconds = 0,
                    restSeconds = 120,
                    status = "COMPLETED",
                    startedAtEpochMillis = 1_735_000_003_000L,
                    completedAtEpochMillis = 1_735_000_006_600L,
                    hasStructuralChanges = true,
                    healthConnectSessionId = "hc-strength-99",
                    notes = "Felt strong",
                    isSessionOnlyTailoring = true,
                ),
            ),
            sessionSets = listOf(
                SessionSetEntity(
                    setId = 77L,
                    sessionId = "session-1",
                    exerciseOrder = 0,
                    exerciseId = "custom_landmine_press",
                    exerciseName = "Landmine Press",
                    movementPattern = "HORIZONTAL_PUSH",
                    setNumber = 1,
                    setType = "TOP",
                    weightLbs = 95.0,
                    repsOrSeconds = 8,
                    isTimedSet = false,
                    rir = 2,
                    isCompleted = true,
                    completedAtEpochMillis = 1_735_000_004_000L,
                    targetRir = 2,
                ),
                SessionSetEntity(
                    setId = 78L,
                    sessionId = "session-1",
                    exerciseOrder = 0,
                    exerciseId = "custom_landmine_press",
                    exerciseName = "Landmine Press",
                    movementPattern = "HORIZONTAL_PUSH",
                    setNumber = 2,
                    setType = "WORKING",
                    weightLbs = 85.0,
                    repsOrSeconds = 10,
                    isTimedSet = false,
                    rir = null,
                    isCompleted = false,
                    completedAtEpochMillis = null,
                    targetRir = null,
                ),
            ),
            coachingCues = listOf(
                CoachingCueEntity(
                    cueKey = "run_focus_active",
                    category = "RUN_FOCUS",
                    payloadJson = """{"capBpm":142}""",
                    sourceWorkoutKey = "run:hc-run-1",
                    updatedAtEpochMillis = 1_735_000_005_000L,
                    expiresAtEpochMillis = null,
                    isDismissed = false,
                ),
            ),
        )
        val payload = BackupPayload(
            roomSchemaVersion = FitDatabase.SCHEMA_VERSION,
            exportedAtEpochMillis = 1_735_000_010_000L,
            settings = settings,
            tables = tables,
        )

        val encoded = BackupJsonCodec.encodePayload(payload)
        val decoded = BackupJsonCodec.decodePayload(encoded)

        assertEquals(payload, decoded)
        assertNull(decoded.tables.sessionSets[1].rir)
        assertNull(decoded.tables.sessionSets[1].targetRir)
        assertNull(decoded.tables.sessionSets[1].completedAtEpochMillis)
        assertNull(decoded.tables.coachingCues[0].expiresAtEpochMillis)
    }

    /**
     * Verifies future `formatVersion` and `roomSchemaVersion` values are rejected cleanly.
     */
    @Test
    fun decode_withFutureVersions_throwsUnsupportedVersionErrors() {
        val futureFormatJson = """
            {"format":"simplyfit-backup","formatVersion":99,"roomSchemaVersion":5,
             "exportedAtEpochMillis":1,"kdf":"PBKDF2WithHmacSHA256","kdfIterations":120000,
             "saltBase64":"AA==","ivBase64":"AA==","ciphertextBase64":"AA=="}
        """.trimIndent()
        val formatException = assertThrows(BackupFormatException::class.java) {
            BackupJsonCodec.decodeEnvelope(futureFormatJson)
        }
        assertEquals(BackupFormatErrorReason.UNSUPPORTED_FORMAT_VERSION, formatException.reason)

        val futureSchemaJson = """
            {"format":"simplyfit-backup","formatVersion":1,"roomSchemaVersion":99,
             "exportedAtEpochMillis":1,"kdf":"PBKDF2WithHmacSHA256","kdfIterations":120000,
             "saltBase64":"AA==","ivBase64":"AA==","ciphertextBase64":"AA=="}
        """.trimIndent()
        val schemaException = assertThrows(BackupFormatException::class.java) {
            BackupJsonCodec.decodeEnvelope(futureSchemaJson)
        }
        assertEquals(BackupFormatErrorReason.UNSUPPORTED_SCHEMA_VERSION, schemaException.reason)
    }

    /**
     * Verifies trailing garbage after a valid JSON object is strictly rejected.
     */
    @Test
    fun decode_withTrailingGarbage_throwsTrailingTokensError() {
        val trailingPayload = """{"roomSchemaVersion":5,"tables":{}} trailing"""
        val exception = assertThrows(BackupFormatException::class.java) {
            BackupJsonCodec.decodePayload(trailingPayload)
        }
        assertEquals(BackupFormatErrorReason.TRAILING_TOKENS, exception.reason)
    }

    /**
     * Verifies missing optional settings and table fields fall back cleanly to safe defaults.
     */
    @Test
    fun decodePayload_withMissingOptionalFields_defaultsSafely() {
        val minimalPayload = """
            {
              "roomSchemaVersion": 5,
              "tables": {
                "workout_templates": [
                  { "templateId": "legacy_template" }
                ],
                "coaching_cues": [
                  { "cueKey": "legacy_cue" }
                ]
              }
            }
        """.trimIndent()

        val decoded = BackupJsonCodec.decodePayload(minimalPayload)

        assertEquals(UserSettings(), decoded.settings)
        assertEquals(0, decoded.tables.runAnnotations.size)
        assertEquals(1, decoded.tables.workoutTemplates.size)
        assertEquals(false, decoded.tables.workoutTemplates.first().isArchived)
        assertEquals("[]", decoded.tables.workoutTemplates.first().slotsJson)
        assertEquals(1, decoded.tables.coachingCues.size)
        assertEquals(false, decoded.tables.coachingCues.first().isDismissed)
        assertNull(decoded.tables.coachingCues.first().expiresAtEpochMillis)
    }
}
