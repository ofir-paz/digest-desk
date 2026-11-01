package com.ofirpaz.digestdesk.core.data.importer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ofirpaz.digestdesk.core.data.EditionRepository
import com.ofirpaz.digestdesk.core.data.db.DeskDatabase
import com.ofirpaz.digestdesk.core.data.files.EditionFileStore
import com.ofirpaz.digestdesk.core.model.LibraryFilter
import com.ofirpaz.digestdesk.core.model.ParseResult
import com.ofirpaz.digestdesk.core.security.Vault
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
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

/**
 * End to end on the owner's real editions, when present on this machine (git-ignored). It checks the
 * brief's acceptance test: a word that appears only in the body of one edition finds that edition.
 * The word is chosen at run time, so no personal text is written into this file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RealEditionsImportTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var db: DeskDatabase
    private lateinit var files: EditionFileStore
    private lateinit var repo: EditionRepository

    private val root: File? = run {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) dir = dir.parentFile
        dir?.let { File(it, "seed-data-repo/editions") }?.takeIf { it.isDirectory }
    }
    private val editionDirs = root?.listFiles { f -> File(f, "edition.json").exists() }?.sortedBy { it.name }.orEmpty()

    @Before
    fun setUp() {
        assumeTrue("real editions not present on this machine", editionDirs.isNotEmpty())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DeskDatabase::class.java).allowMainThreadQueries().build()
        files = EditionFileStore(File(tmp.root, "editions"), Vault.forTesting())
        repo = EditionRepository(db, files)
    }

    @After
    fun tearDown() {
        if (::db.isInitialized) db.close()
    }

    private fun zipOfRealEditions(): ByteArrayInputStream {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            for (dir in editionDirs) for (name in listOf("edition.json", "edition.html")) {
                z.putNextEntry(ZipEntry("editions/${dir.name}/$name")); z.write(File(dir, name).readBytes()); z.closeEntry()
            }
        }
        return ByteArrayInputStream(out.toByteArray())
    }

    @Test
    fun `a zip of every real edition imports, stores encrypted pages and searches by body-only words`() = runBlocking {
        val report = EditionZipImporter.import(zipOfRealEditions(), repo)
        assertEquals("failures: ${report.failures}", editionDirs.size, report.added)
        assertTrue(report.failures.isEmpty())
        assertEquals(editionDirs.size, repo.library().first().size)

        // Every stored page decrypts back to exactly the original.
        for (dir in editionDirs) {
            assertEquals(File(dir, "edition.html").readText(), repo.editionHtml(dir.name))
        }

        // Pick, for each edition, a long word that is in its body and in no other edition's body.
        val bodies = editionDirs.associate { dir ->
            val parsed = (EditionParser.parse(File(dir, "edition.json").readText(), File(dir, "edition.html").readText()) as ParseResult.Success).edition
            dir.name to parsed.bodyText.lowercase().split(Regex("""[^\p{L}]+""")).filter { it.length >= 9 }.toSet()
        }
        var checked = 0
        for ((id, words) in bodies) {
            // Search matches word prefixes ("quokka" finds "quokkaquark"), so "unique" must also mean that
            // no word in any other edition starts with it.
            val unique = words.filter { w -> bodies.filterKeys { it != id }.values.none { other -> other.any { it.startsWith(w) } } }.sorted()
            if (unique.isEmpty()) continue
            val word = unique.first()
            val hits = repo.library(LibraryFilter.All, word).first().map { it.id }
            assertEquals("a word only in $id's body finds exactly $id", listOf(id), hits)
            checked++
        }
        assertTrue("at least one edition had a body-only word to test", checked >= 1)
        println("body-only search verified on $checked of ${editionDirs.size} real editions")
    }
}
