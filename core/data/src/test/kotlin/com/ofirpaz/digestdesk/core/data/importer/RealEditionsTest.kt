package com.ofirpaz.digestdesk.core.data.importer

import com.ofirpaz.digestdesk.core.model.ParseResult
import com.ofirpaz.digestdesk.core.model.PaperMatch
import com.ofirpaz.digestdesk.core.model.ParsedEdition
import com.ofirpaz.digestdesk.core.model.QuestionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

private fun repoFile(path: String): File {
    // Gradle runs unit tests with the module directory as the working directory.
    var dir: File? = File("").absoluteFile
    while (dir != null && !File(dir, "settings.gradle.kts").exists()) dir = dir.parentFile
    return File(dir ?: File(""), path)
}

/** The multiple-choice fixture that ships in the repo (reference/fixtures/mcq-quiz.html). */
class McqFixtureTest {
    @Test
    fun `parses the real multiple choice fragment`() {
        val html = repoFile("reference/fixtures/mcq-quiz.html")
        assumeTrue("fixture missing", html.exists())
        val json = """{"id":"spotlight-0","kind":"spotlight","n":0,"date":"2026-11-02","title":"Preview",
            "quiz":{"id":"preview","type":"mcq","count":2}}"""
        val r = EditionParser.parse(json, html.readText()) as ParseResult.Success
        val qs = r.edition.questions
        assertEquals(2, qs.size)
        assertTrue(qs.all { it.kind == QuestionKind.Mcq && it.options.size == 4 && it.answer != null })
        assertEquals("preview", qs[0].quizId)
        assertTrue("math survives in the stem html", "<svg" in qs[0].stemHtml || "mjx-container" in qs[0].stemHtml)
        assertTrue("no import warnings", r.edition.warnings.isEmpty())
    }
}

/**
 * Runs the importer over the owner's real editions when they are present on this machine
 * (`seed-data-repo/editions/`, git-ignored because they hold personal notes). Skipped on a fresh clone.
 * It asserts structure only, never content, so nothing personal is written into the test.
 */
class RealEditionsTest {
    private val root = repoFile("seed-data-repo/editions")
    private val dirs = root.listFiles { f -> File(f, "edition.json").exists() }?.sortedBy { it.name }.orEmpty()

    private fun parse(dir: File): ParsedEdition {
        val r = EditionParser.parse(File(dir, "edition.json").readText(), File(dir, "edition.html").readText())
        return (r as? ParseResult.Success ?: error("${dir.name}: ${(r as ParseResult.Failure).reason}")).edition
    }

    @Test
    fun `every real edition imports without warnings`() {
        assumeTrue("real editions not present on this machine", dirs.isNotEmpty())
        for (dir in dirs) {
            val e = parse(dir)
            assertTrue("${dir.name}: warnings ${e.warnings}", e.warnings.isEmpty())
            assertTrue("${dir.name}: has blocks", e.blockCount > 30)
            assertTrue("${dir.name}: has search text", e.bodyText.length > 5_000)
            assertTrue("${dir.name}: has an outline", e.outline.size >= 6)
        }
    }

    @Test
    fun `every catalog paper is tied to a section`() {
        assumeTrue("real editions not present on this machine", dirs.isNotEmpty())
        for (dir in dirs) {
            val e = parse(dir)
            val unmatched = e.papers.filter { it.match == PaperMatch.CatalogOnly || it.match == PaperMatch.SectionOnly }
            assertTrue("${dir.name}: ${unmatched.size} paper(s) not tied to a section", unmatched.isEmpty())
            assertEquals("${dir.name}: one section per catalog paper", e.meta.papers.size, e.papers.size)
        }
    }

    @Test
    fun `written quiz questions match the catalog`() {
        assumeTrue("real editions not present on this machine", dirs.isNotEmpty())
        for (dir in dirs) {
            val e = parse(dir)
            val quiz = e.meta.quiz ?: continue
            val open = e.questions.count { it.kind == QuestionKind.Open }
            assertEquals("${dir.name}: question count", quiz.count, open)
            assertEquals("${dir.name}: challenge", quiz.challenge, e.questions.any { it.kind == QuestionKind.Challenge })
            assertTrue("${dir.name}: leftover instructions are not a question", e.questions.none { "snooze" in it.stemText.lowercase() })
        }
    }
}
