package com.ofirpaz.digestdesk.core.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ofirpaz.digestdesk.core.data.EditionRepository
import com.ofirpaz.digestdesk.core.data.files.EditionFileStore
import com.ofirpaz.digestdesk.core.data.importer.resource
import com.ofirpaz.digestdesk.core.security.Vault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReadingPositionTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: DeskDatabase
    private lateinit var repo: EditionRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DeskDatabase::class.java).allowMainThreadQueries().build()
        repo = EditionRepository(db, EditionFileStore(File(tmp.root, "editions"), Vault.forTesting()))
        runBlocking {
            repo.import(resource("issue-9/edition.json"), resource("issue-9/edition.html"))
            repo.import(resource("spotlight-9/edition.json"), resource("spotlight-9/edition.html"))
        }
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `a never opened edition has no reading state`() = runBlocking {
        assertNull(repo.readingState("issue-9"))
    }

    @Test
    fun `the position is saved and read back`() = runBlocking {
        assertFalse(repo.savePosition("issue-9", block = 17, offset = -12.5f, progress = 0.4f))
        val s = repo.readingState("issue-9")!!
        assertEquals(17, s.anchorBlock)
        assertEquals(-12.5f, s.anchorOffset!!, 0f)
        assertEquals(0.4f, s.progress, 0f)
        assertFalse(s.read)
    }

    @Test
    fun `the library shows progress while reading`() = runBlocking {
        repo.savePosition("issue-9", 5, 0f, 0.42f)
        val row = repo.library().first().single { it.id == "issue-9" }
        assertEquals(0.42f, row.progress, 0.001f)
        assertFalse(row.read)
    }

    @Test
    fun `passing 93 percent marks the edition read exactly once`() = runBlocking {
        assertFalse(repo.savePosition("issue-9", 30, 0f, 0.92f))
        assertTrue("the crossing call reports it", repo.savePosition("issue-9", 33, 0f, 0.94f))
        assertTrue(repo.readingState("issue-9")!!.read)
        assertFalse("later saves do not report it again", repo.savePosition("issue-9", 36, 0f, 1f))
        repo.savePosition("issue-9", 2, 0f, 0.05f)   // scroll back to the top
        assertTrue("scrolling back up does not un-read it", repo.readingState("issue-9")!!.read)
    }

    @Test
    fun `reading again after marking unread by hand only re-reads on a fresh crossing`() = runBlocking {
        repo.savePosition("issue-9", 33, 0f, 0.95f)
        repo.setRead("issue-9", false)
        assertFalse(repo.savePosition("issue-9", 34, 0f, 0.96f))   // already past the line: no new crossing
        assertFalse(repo.readingState("issue-9")!!.read)
        repo.savePosition("issue-9", 10, 0f, 0.2f)                 // back up the page
        assertTrue(repo.savePosition("issue-9", 35, 0f, 0.95f))    // then down again: counts
        assertTrue(repo.readingState("issue-9")!!.read)
    }

    @Test
    fun `marking read or unread by hand keeps the place`() = runBlocking {
        repo.savePosition("issue-9", 20, -3f, 0.5f)
        repo.setRead("issue-9", true)
        val s = repo.readingState("issue-9")!!
        assertTrue(s.read)
        assertEquals(20, s.anchorBlock)
        assertEquals(0.5f, s.progress, 0f)
        repo.setRead("issue-9", false)
        assertEquals(20, repo.readingState("issue-9")!!.anchorBlock)
    }

    @Test
    fun `odd values are clamped, not trusted`() = runBlocking {
        repo.savePosition("issue-9", block = -5, offset = 3f, progress = 7f)
        val s = repo.readingState("issue-9")!!
        assertEquals(0, s.anchorBlock)
        assertEquals(1f, s.progress, 0f)
    }

    @Test
    fun `neighbours are the next older and newer editions`() = runBlocking {
        // Library order is newest first: spotlight-9 (5 Jan) then issue-9 (1 Jan).
        val a = repo.neighbours("spotlight-9")
        assertNull(a.newer)
        assertEquals("issue-9", a.older?.id)
        val b = repo.neighbours("issue-9")
        assertEquals("spotlight-9", b.newer?.id)
        assertNull(b.older)
        val none = repo.neighbours("missing")
        assertNull(none.older); assertNull(none.newer)
    }

    @Test
    fun `position survives an edition being updated`() = runBlocking {
        repo.savePosition("issue-9", 12, -4f, 0.3f)
        repo.import(resource("issue-9/edition.json"), resource("issue-9/edition.html").replace("quokkaquark", "other"))
        assertEquals(12, repo.readingState("issue-9")!!.anchorBlock)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReadingMergeTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: DeskDatabase
    private lateinit var repo: EditionRepository
    private var now = 1_800_000_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DeskDatabase::class.java).allowMainThreadQueries().build()
        repo = EditionRepository(db, EditionFileStore(File(tmp.root, "editions"), Vault.forTesting())) { now }
    }

    @After
    fun tearDown() = db.close()

    private fun rec(id: String, at: String, progress: Float = 0.5f, read: Boolean = false) =
        com.ofirpaz.digestdesk.core.model.ReadingRecord(id, read, null, progress, 10, -3f, at)

    @Test
    fun `new records are added, newer ones replace, older ones are kept out`() = runBlocking {
        repo.savePosition("issue-1", 5, 0f, 0.3f)                               // updatedAt = 2027-01-15 (clock)
        val mine = repo.readingRecords().single().updatedAt
        val older = rec("issue-1", "2020-01-01T00:00:00Z", 0.9f)
        val newer = rec("issue-2", "2030-01-01T00:00:00Z")
        val replace = rec("issue-1", "2099-01-01T00:00:00Z", 0.8f, read = true)

        assertEquals(com.ofirpaz.digestdesk.core.data.MergeCounts(1, 0, 1), repo.previewReading(listOf(older, newer)))
        assertEquals("a preview changes nothing", 1, repo.readingRecords().size)

        repo.mergeReading(listOf(older, newer))
        assertEquals("the older record did not overwrite", mine, repo.readingRecords().first { it.editionId == "issue-1" }.updatedAt)
        assertEquals(2, repo.readingRecords().size)

        assertEquals(com.ofirpaz.digestdesk.core.data.MergeCounts(0, 1, 0), repo.mergeReading(listOf(replace)))
        assertTrue(repo.readingState("issue-1")!!.read)
        assertEquals(0.8f, repo.readingState("issue-1")!!.progress, 0f)
    }

    @Test
    fun `export then import elsewhere reproduces the reading state`() = runBlocking {
        repo.savePosition("issue-1", 12, -4f, 0.6f)
        repo.setRead("issue-2", true)
        val exported = repo.readingRecords()
        val other = EditionRepository(
            Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DeskDatabase::class.java).allowMainThreadQueries().build(),
            EditionFileStore(File(tmp.root, "other"), Vault.forTesting()),
        )
        other.mergeReading(exported)
        assertEquals(exported.toSet(), other.readingRecords().toSet())
    }
}
