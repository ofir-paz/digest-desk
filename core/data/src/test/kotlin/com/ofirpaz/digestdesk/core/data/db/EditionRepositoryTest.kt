package com.ofirpaz.digestdesk.core.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ofirpaz.digestdesk.core.data.EditionRepository
import com.ofirpaz.digestdesk.core.data.ImportOutcome
import com.ofirpaz.digestdesk.core.data.files.EditionFileStore
import com.ofirpaz.digestdesk.core.data.importer.resource
import com.ofirpaz.digestdesk.core.model.EditionKind
import com.ofirpaz.digestdesk.core.model.LibraryFilter
import com.ofirpaz.digestdesk.core.model.LibraryGrouping
import com.ofirpaz.digestdesk.core.model.OutlineKind
import com.ofirpaz.digestdesk.core.model.PaperMatch
import com.ofirpaz.digestdesk.core.model.QuestionKind
import com.ofirpaz.digestdesk.core.security.Vault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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

/** Runs the real Room database and full-text index (unencrypted here; SQLCipher is covered on-device). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EditionRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: DeskDatabase
    private lateinit var files: EditionFileStore
    private lateinit var repo: EditionRepository
    private var now = 1_800_000_000_000L

    private val issueJson get() = resource("issue-9/edition.json")
    private val issueHtml get() = resource("issue-9/edition.html")
    private val spotJson get() = resource("spotlight-9/edition.json")
    private val spotHtml get() = resource("spotlight-9/edition.html")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DeskDatabase::class.java).allowMainThreadQueries().build()
        files = EditionFileStore(File(tmp.root, "editions"), Vault.forTesting())
        repo = EditionRepository(db, files) { now }
    }

    @After
    fun tearDown() = db.close()

    private fun importBoth() = runBlocking {
        repo.import(issueJson, issueHtml)
        repo.import(spotJson, spotHtml)
    }

    private fun ids(filter: LibraryFilter = LibraryFilter.All, query: String = "") =
        runBlocking { repo.library(filter, query).first().map { it.id } }

    @Test
    fun `imports editions and lists them newest first`() {
        importBoth()
        assertEquals(listOf("spotlight-9", "issue-9"), ids()) // 5 Jan before 1 Jan
        val rows = runBlocking { repo.library().first() }
        assertEquals(EditionKind.Spotlight, rows[0].kind)
        assertEquals("Spotlight 9", rows[0].label)
        assertEquals(7, rows[1].visibleMinutes)
        assertEquals(12, rows[1].fullMinutes)
        assertEquals("open", rows[1].quizType)
        assertEquals("mcq", rows[0].quizType)
        assertEquals("me", rows[0].audience)
    }

    @Test
    fun `groups by month with readable titles`() {
        importBoth()
        val months = LibraryGrouping.byMonth(runBlocking { repo.library().first() })
        assertEquals(listOf("January 2026"), months.map { it.title })
        assertEquals(2, months.single().editions.size)
        assertEquals("October 2026", LibraryGrouping.monthTitle("2026-10"))
        assertEquals("junk", LibraryGrouping.monthTitle("junk"))
    }

    @Test
    fun `import outcomes`() = runBlocking {
        assertTrue(repo.import(issueJson, issueHtml) is ImportOutcome.Added)
        assertTrue(repo.import(issueJson, issueHtml) is ImportOutcome.Unchanged)
        val changed = repo.import(issueJson, issueHtml.replace("quokkaquark", "newword"))
        assertTrue(changed is ImportOutcome.Updated)
        assertTrue("the stored page is the new one", repo.editionHtml("issue-9")!!.contains("newword"))
        assertTrue(repo.import(issueJson, issueHtml.replace("quokkaquark", "newword")) is ImportOutcome.Unchanged)
    }

    @Test
    fun `a failed import changes nothing`() = runBlocking {
        repo.import(issueJson, issueHtml)
        val broken = repo.import(issueJson, "<p>no wrap here</p>")
        assertTrue(broken is ImportOutcome.Failed)
        assertEquals(issueHtml, repo.editionHtml("issue-9"))
        assertEquals(listOf("issue-9"), ids())
        assertEquals(emptyList<String>(), File(tmp.root, "editions").list()!!.filter { it.endsWith(".new") })
        assertTrue(repo.import("{broken", issueHtml) is ImportOutcome.Failed)
    }

    @Test
    fun `a hostile edition id is refused and writes nothing`() = runBlocking {
        val evil = issueJson.replace("\"issue-9\"", "\"../evil\"")
        val outcome = repo.import(evil, issueHtml)
        assertTrue(outcome is ImportOutcome.Failed)
        assertTrue(ids().isEmpty())
        assertFalse(File(tmp.root, "evil.html.enc").exists())
        assertFalse(File(tmp.root, "editions/../evil.html.enc").exists())
    }

    @Test
    fun `search finds words anywhere including inside collapsed sections`() {
        importBoth()
        assertEquals(listOf("issue-9"), ids(query = "zetafoxtrot"))      // only in a "Go deeper" body
        assertEquals(listOf("issue-9"), ids(query = "quokka"))           // prefix of a body word
        assertEquals(listOf("issue-9"), ids(query = "QUOKKAQUARK"))      // case-insensitive
        assertEquals(listOf("spotlight-9"), ids(query = "omega"))        // a paper title
        assertEquals(listOf("issue-9"), ids(query = "nemo"))             // a paper author
        assertEquals(listOf("spotlight-9", "issue-9"), ids(query = "imaginary")) // titles of both
        assertEquals(listOf("issue-9"), ids(query = "imaginary quokka")) // all words must match
        assertTrue(ids(query = "nothingmatchesthis").isEmpty())
    }

    @Test
    fun `search text from the user cannot break the query`() {
        importBoth()
        for (nasty in listOf("\"", "(", "a AND", "NOT", "col:x", "*", "' OR 1=1 --", "NEAR/3", "\"unbalanced", "))((")) {
            ids(query = nasty) // must not throw
        }
        assertEquals(listOf("spotlight-9", "issue-9"), ids(query = "   "))
        assertEquals(listOf("spotlight-9", "issue-9"), ids(query = "\"()*"))
    }

    @Test
    fun `search index follows updates and deletes`() = runBlocking {
        importBoth()
        repo.import(issueJson, issueHtml.replace("quokkaquark", "marmotmarmot"))
        assertTrue(ids(query = "quokkaquark").isEmpty())
        assertEquals(listOf("issue-9"), ids(query = "marmotmarmot"))
        repo.delete("issue-9")
        assertTrue(ids(query = "marmotmarmot").isEmpty())
        assertEquals(listOf("spotlight-9"), ids())
        assertNull(repo.editionHtml("issue-9"))
    }

    @Test
    fun `filters`() {
        importBoth()
        assertEquals(listOf("issue-9"), ids(LibraryFilter.Issues))
        assertEquals(listOf("spotlight-9"), ids(LibraryFilter.Spotlights))
        assertEquals(listOf("spotlight-9", "issue-9"), ids(LibraryFilter.Unread))
        runBlocking { repo.setRead("issue-9", true) }
        assertEquals(listOf("spotlight-9"), ids(LibraryFilter.Unread))
        assertEquals(listOf("issue-9"), ids(LibraryFilter.Issues, query = "zetafoxtrot"))
        assertTrue(ids(LibraryFilter.Spotlights, query = "zetafoxtrot").isEmpty())
    }

    @Test
    fun `read state is kept when an edition is updated`() = runBlocking {
        repo.import(issueJson, issueHtml)
        repo.setRead("issue-9", true)
        repo.import(issueJson, issueHtml.replace("quokkaquark", "other"))
        val row = repo.library().first().single()
        assertTrue(row.read)
        assertEquals(1f, row.progress, 0f)
        repo.setRead("issue-9", false)
        assertFalse(repo.library().first().single().read)
    }

    @Test
    fun `details round trip papers, outline and questions`() = runBlocking {
        importBoth()
        val issue = repo.detail("issue-9")!!
        assertEquals(5, issue.papers.size)
        assertEquals(PaperMatch.CatalogOnly, issue.papers.last().match)
        assertEquals("arxiv:2601.00001", issue.papers.first().key)
        assertEquals(OutlineKind.Overview, issue.outline.first().kind)
        assertEquals(38, issue.blockCount)
        assertEquals(listOf("1", "2", "challenge"), issue.questions.map { it.number })
        assertEquals("futureField survives in the raw catalog entry", "issue-9", issue.meta.id)

        val spot = repo.detail("spotlight-9")!!
        val q = spot.questions.first()
        assertEquals(QuestionKind.Mcq, q.kind)
        assertEquals(listOf("A", "B", "C", "D"), q.options.map { it.letter })
        assertEquals("option c", q.options[2].text)
        assertEquals("C", q.answer)
        assertNull(repo.detail("missing"))
    }

    @Test
    fun `deleteEverything leaves nothing behind`() = runBlocking {
        importBoth()
        repo.setRead("issue-9", true)
        repo.deleteEverything()
        assertTrue(ids().isEmpty())
        assertTrue(ids(query = "quokka").isEmpty())
        assertTrue(files.ids().isEmpty())
        assertNotNull(repo.library().first())
        assertEquals(0, repo.count().first())
    }
}
