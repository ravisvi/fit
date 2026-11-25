package com.ravi.fit.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ravi.fit.domain.aerobic.RunTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric + in-memory Room integration tests verifying [RunAnnotationDao] queries, reactive
 * observation, and `@Upsert` conflict replacement inside [FitDatabase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RunAnnotationDaoTest {

    /** In-memory [FitDatabase] recreated fresh before every test case. */
    private lateinit var database: FitDatabase

    /** Real [RunAnnotationDao] backed by [database]. */
    private lateinit var dao: RunAnnotationDao

    /**
     * Builds an isolated in-memory [FitDatabase] allowing main-thread queries on API 34.
     */
    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            FitDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = database.runAnnotationDao()
    }

    /**
     * Closes the in-memory [FitDatabase] after each test to release SQLite connections.
     */
    @After
    fun tearDown() {
        database.close()
    }

    /**
     * Verifies [RunAnnotationDao.getAnnotation] returns `null` when the requested `sessionId` is absent.
     */
    @Test
    fun getAnnotation_whenSessionIdIsMissing_returnsNull() = runTest {
        dao.upsertAnnotation(
            createAnnotation(
                sessionId = "existing-session",
                runTag = RunTag.EASY_Z2,
                notes = "Easy base run",
                updatedAtMillis = 1_700_000_000_000L,
            ),
        )

        val missingResult = dao.getAnnotation("non-existent-session")

        assertNull(missingResult)
    }

    /**
     * Verifies [RunAnnotationDao.upsertAnnotation] inserts a new row that can be retrieved verbatim
     * via [RunAnnotationDao.getAnnotation].
     */
    @Test
    fun upsertAnnotation_whenInsertingNewSession_persistsAndQueriesById() = runTest {
        val expected = createAnnotation(
            sessionId = "hc-run-101",
            runTag = RunTag.NRC_LONG,
            notes = "NRC Sunday 10K Guided Run",
            updatedAtMillis = 1_710_100_000_000L,
        )

        dao.upsertAnnotation(expected)
        val loaded = dao.getAnnotation("hc-run-101")

        assertEquals(expected, loaded)
    }

    /**
     * Verifies [RunAnnotationDao.upsertAnnotation] overwrites `runTagName`, `notes`, and timestamp cleanly
     * when called again with an existing `sessionId`, without duplicating rows or altering sibling rows.
     */
    @Test
    fun upsertAnnotation_whenSessionIdAlreadyExists_overwritesTagAndNotesCleanly() = runTest {
        val initial = createAnnotation("hc-run-202", RunTag.EASY_Z2, "Felt easy", 1_000L)
        val sibling = createAnnotation("hc-run-203", RunTag.RECOVERY, "Shakeout jog", 1_500L)
        val updated = createAnnotation("hc-run-202", RunTag.NRC_SPEED, "NRC Tempo Intervals", 2_500L)

        dao.upsertAnnotation(initial)
        dao.upsertAnnotation(sibling)
        dao.upsertAnnotation(updated)

        assertEquals(updated, dao.getAnnotation("hc-run-202"))
        assertEquals(sibling, dao.getAnnotation("hc-run-203"))
        assertEquals(2, dao.observeAllAnnotations().first().size)
    }

    /**
     * Verifies [RunAnnotationDao.observeAllAnnotations] emits initial empty state followed by live
     * table snapshots as annotations are inserted and updated.
     */
    @Test
    fun observeAllAnnotations_emitsInitialInsertAndUpdateSnapshotsReactively() = runTest {
        val emissions = Channel<List<RunAnnotationEntity>>(Channel.UNLIMITED)
        backgroundScope.launch(Dispatchers.IO) {
            dao.observeAllAnnotations().collect { snapshot -> emissions.send(snapshot) }
        }
        val firstRow = createAnnotation("hc-run-301", RunTag.EASY_Z2, "Morning Z2", 10_000L)
        val updatedRow = createAnnotation("hc-run-301", RunTag.NRC_SPEED, "Fartlek", 20_000L)

        assertEquals(emptyList<RunAnnotationEntity>(), emissions.receive())
        dao.upsertAnnotation(firstRow)
        assertEquals(listOf(firstRow), emissions.receive())
        dao.upsertAnnotation(updatedRow)
        assertEquals(listOf(updatedRow), emissions.receive())
    }

    /**
     * Constructs a [RunAnnotationEntity] fixture with the provided metadata fields.
     *
     * @param sessionId Health Connect exercise session identifier.
     * @param runTag Domain [RunTag] serialized via its enum name.
     * @param notes Qualitative athlete notes for the run.
     * @param updatedAtMillis Epoch millisecond timestamp assigned to the record.
     */
    private fun createAnnotation(
        sessionId: String,
        runTag: RunTag,
        notes: String,
        updatedAtMillis: Long,
    ): RunAnnotationEntity {
        return RunAnnotationEntity(
            sessionId = sessionId,
            runTagName = runTag.name,
            notes = notes,
            updatedAtEpochMillis = updatedAtMillis,
        )
    }
}
