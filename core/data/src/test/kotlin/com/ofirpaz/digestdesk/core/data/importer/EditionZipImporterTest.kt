package com.ofirpaz.digestdesk.core.data.importer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ofirpaz.digestdesk.core.data.EditionRepository
import com.ofirpaz.digestdesk.core.data.db.DeskDatabase
import com.ofirpaz.digestdesk.core.data.files.EditionFileStore
import com.ofirpaz.digestdesk.core.security.Vault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EditionZipImporterTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: DeskDatabase
    private lateinit var repo: EditionRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DeskDatabase::class.java).allowMainThreadQueries().build()
        repo = EditionRepository(db, EditionFileStore(File(tmp.root, "editions"), Vault.forTesting()))
    }

    @After
    fun tearDown() = db.close()

    private fun zip(vararg entries: Pair<String, String>): ByteArrayInputStream {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for ((name, text) in entries) {
                z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry()
            }
        }
        return ByteArrayInputStream(out.toByteArray())
    }

    private fun import(input: ByteArrayInputStream) = runBlocking { EditionZipImporter.import(input, repo) }
    private fun ids() = runBlocking { repo.library().first().map { it.id } }

    private val issueJson get() = resource("issue-9/edition.json")
    private val issueHtml get() = resource("issue-9/edition.html")
    private val spotJson get() = resource("spotlight-9/edition.json")
    private val spotHtml get() = resource("spotlight-9/edition.html")

    @Test
    fun `imports the data repo layout`() {
        val r = import(zip(
            "editions/issue-9/edition.json" to issueJson, "editions/issue-9/edition.html" to issueHtml,
            "editions/spotlight-9/edition.json" to spotJson, "editions/spotlight-9/edition.html" to spotHtml,
            "schema/edition.schema.json" to "{}", "README.md" to "ignored",
        ))
        assertEquals(2, r.added)
        assertTrue(r.failures.isEmpty())
        assertEquals(listOf("spotlight-9", "issue-9"), ids())
    }

    @Test
    fun `importing again changes nothing`() {
        val bytes = zip("issue-9/edition.json" to issueJson, "issue-9/edition.html" to issueHtml)
        import(bytes)
        val again = import(zip("issue-9/edition.json" to issueJson, "issue-9/edition.html" to issueHtml))
        assertEquals(0, again.imported)
        assertEquals(1, again.unchanged)
    }

    @Test
    fun `a zip of loose files at the top level works`() {
        val r = import(zip("edition.json" to issueJson, "edition.html" to issueHtml))
        assertEquals(1, r.added)
    }

    @Test
    fun `mac metadata and unrelated files are skipped`() {
        val r = import(zip(
            "__MACOSX/editions/issue-9/._edition.json" to "junk",
            "editions/issue-9/edition.json" to issueJson, "editions/issue-9/edition.html" to issueHtml,
            "editions/issue-9/notes.txt" to "x",
        ))
        assertEquals(1, r.added)
        assertTrue(r.failures.isEmpty())
    }

    @Test
    fun `an edition missing a file is reported and the others still import`() {
        val r = import(zip(
            "a/edition.json" to issueJson,
            "b/edition.json" to spotJson, "b/edition.html" to spotHtml,
        ))
        assertEquals(1, r.added)
        assertEquals(1, r.failures.size)
        assertTrue(r.failures.single().startsWith("a:"))
        assertEquals(listOf("spotlight-9"), ids())
    }

    @Test
    fun `a broken edition does not stop the rest`() {
        val r = import(zip(
            "bad/edition.json" to "{nope", "bad/edition.html" to "<div class=\"wrap\"></div>",
            "good/edition.json" to issueJson, "good/edition.html" to issueHtml,
        ))
        assertEquals(1, r.added)
        assertEquals(1, r.failures.size)
        assertFalse("no raw json in messages", r.failures.single().contains("nope"))
    }

    @Test
    fun `hostile entry names and ids write nothing outside the app folder`() {
        val evilJson = issueJson.replace("\"issue-9\"", "\"../../evil\"")
        val r = import(zip(
            "../../../evil/edition.json" to evilJson, "../../../evil/edition.html" to issueHtml,
            "x/../../edition.json" to issueJson, "x/../../edition.html" to issueHtml,
        ))
        assertEquals(1, r.failures.size) // the bad id
        assertEquals(1, r.added)         // the traversal-looking path is only a grouping key
        assertFalse(File(tmp.root, "../evil").exists())
        assertFalse(File(tmp.root, "evil.html.enc").exists())
    }

    @Test
    fun `not a zip and empty zip give clear messages`() {
        val notZip = import(ByteArrayInputStream("hello, not a zip file".toByteArray()))
        assertTrue(notZip.failures.single().contains("valid zip") || notZip.failures.single().contains("No editions"))
        assertEquals(0, notZip.imported)

        val empty = import(zip("readme.txt" to "hi"))
        assertEquals(listOf("No editions found in that zip"), empty.failures)
    }

    @Test
    fun `an oversized file is refused`() {
        val huge = "x".repeat(13 * 1024 * 1024)
        val r = import(zip("big/edition.json" to issueJson, "big/edition.html" to huge))
        assertEquals(0, r.imported)
        assertTrue(r.failures.any { "too large" in it })
    }
}
