package com.ofirpaz.digestdesk.core.data.importer

import com.ofirpaz.digestdesk.core.model.EditionKind
import com.ofirpaz.digestdesk.core.model.OutlineKind
import com.ofirpaz.digestdesk.core.model.PaperMatch
import com.ofirpaz.digestdesk.core.model.ParseResult
import com.ofirpaz.digestdesk.core.model.ParsedEdition
import com.ofirpaz.digestdesk.core.model.QuestionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun resource(path: String): String =
    EditionParserTest::class.java.getResourceAsStream("/synthetic/$path")!!.readBytes().toString(Charsets.UTF_8)

internal fun parseSynthetic(id: String): ParsedEdition =
    when (val r = EditionParser.parse(resource("$id/edition.json"), resource("$id/edition.html"))) {
        is ParseResult.Success -> r.edition
        is ParseResult.Failure -> error("Expected success, got: ${r.reason}")
    }

class EditionParserTest {
    private val issue = parseSynthetic("issue-9")
    private val spotlight = parseSynthetic("spotlight-9")

    @Test
    fun `reads the catalog entry`() {
        assertEquals(EditionKind.Issue, issue.kind)
        assertEquals(9, issue.meta.n)
        assertEquals(7, issue.readingTime?.visibleMinutes)
        assertEquals(12, issue.readingTime?.fullMinutes)
        assertEquals(EditionKind.Spotlight, spotlight.kind)
        assertEquals("me", spotlight.meta.audience)
        assertNull(spotlight.readingTime?.fullMinutes)
    }

    @Test
    fun `counts reading blocks with the reader's selector`() {
        // Counted by hand from the fixture, per rule of EditionParser.BLOCK_SELECTOR:
        // 8 top-level + 8 in sections + 3 in details + 2 summaries + 6 in quick takes + 2 tldr items
        // + 4 other list items + 2 quiz items + 3 quiz children = 38.
        assertEquals(38, issue.blockCount)
    }

    @Test
    fun `maps sections to catalog papers by arxiv id, url and title`() {
        val byTitle = issue.papers.associateBy { it.paper.title }

        val alpha = byTitle.getValue("Alpha Paper On Toy Models")
        assertEquals(PaperMatch.Arxiv, alpha.match)
        assertEquals("arxiv:2601.00001", alpha.key)
        assertEquals(0, alpha.sectionIndex)

        // The link has no trailing slash but the catalog does: still the same URL.
        val beta = byTitle.getValue("Beta Essay Without Arxiv")
        assertEquals(PaperMatch.Url, beta.match)
        assertEquals("web:example.org-beta", beta.key)

        // A versioned arXiv link (…v2) still matches.
        assertEquals(PaperMatch.Arxiv, byTitle.getValue("Gamma Quick Result").match)
    }

    @Test
    fun `builds a paper from a section the catalog does not list`() {
        val delta = issue.papers.single { it.match == PaperMatch.SectionOnly }
        assertEquals("Unlisted Delta Item", delta.paper.title)
        assertEquals("FOUNDATIONAL", delta.paper.slot)
        assertEquals("Old field", delta.paper.field)
        assertEquals("quick", delta.paper.role)
        assertEquals("web:example.org-delta", delta.key)
        assertTrue(issue.warnings.any { "no matching catalog paper" in it })
    }

    @Test
    fun `keeps catalog papers that have no section`() {
        val epsilon = issue.papers.single { it.match == PaperMatch.CatalogOnly }
        assertEquals("arxiv:2601.00005", epsilon.key)
        assertNull(epsilon.sectionIndex)
        assertNull(epsilon.blockIndex)
        assertEquals(5, issue.papers.size)
    }

    @Test
    fun `a paper's block index points at its heading`() {
        val alpha = issue.papers.first { it.key == "arxiv:2601.00001" }
        val heading = issue.outline.first { it.title == "Alpha Paper On Toy Models" }
        assertEquals(heading.blockIndex, alpha.blockIndex)
    }

    @Test
    fun `builds the outline in order`() {
        assertEquals(
            listOf(
                OutlineKind.Overview, OutlineKind.Deep, OutlineKind.Deep, OutlineKind.QuickTakes,
                OutlineKind.AlsoMajor, OutlineKind.Calendar, OutlineKind.DidYouKnow, OutlineKind.Quiz,
            ),
            issue.outline.map { it.kind },
        )
        assertEquals("Alpha Paper On Toy Models", issue.outline[1].title) // numbering stripped
        assertEquals(issue.outline.map { it.blockIndex }.sorted(), issue.outline.map { it.blockIndex })
    }

    @Test
    fun `parses written questions and the challenge`() {
        val qs = issue.questions
        assertEquals(listOf("1", "2", "challenge"), qs.map { it.number })
        assertEquals(listOf(QuestionKind.Open, QuestionKind.Open, QuestionKind.Challenge), qs.map { it.kind })
        assertTrue(qs.all { it.quizId == "q9" })
        assertTrue("math is kept in the html", "<svg" in qs[0].stemHtml)
        assertFalse("math graphics stay out of the text", "svg" in qs[0].stemText)
        assertEquals("The challenge text.", qs[2].stemText)
        assertTrue(qs.none { "snoozes" in it.stemText }) // the leftover instructions line is not a question
    }

    @Test
    fun `parses multiple choice questions`() {
        val qs = spotlight.questions
        assertEquals(2, qs.size)
        val q1 = qs[0]
        assertEquals("s9", q1.quizId)
        assertEquals("1", q1.number)
        assertEquals(QuestionKind.Mcq, q1.kind)
        assertEquals("C", q1.answer)
        assertEquals("first concept", q1.concept)
        assertEquals(listOf("A", "B", "C", "D"), q1.options.map { it.letter })
        assertEquals("option c", q1.options[2].text)
        assertTrue(q1.stemText.startsWith("First stem"))
        assertFalse("the number badge is not part of the stem", q1.stemText.startsWith("1"))
        assertEquals("because c.", q1.whyHtml) // the leading "Why:" label is removed
        assertTrue(spotlight.warnings.isEmpty())
    }

    @Test
    fun `search text has the words but no math graphics, scripts or markup`() {
        val text = issue.bodyText
        assertTrue("quokkaquark" in text)
        assertTrue("zetafoxtrot" in text) // inside a collapsed "Go deeper"
        assertTrue("In words: x equals x." in text)
        assertFalse("syntheticChart" in text)
        assertFalse("<" in text)
        assertFalse("M0 0L1 1" in text)
    }

    @Test
    fun `the html is not required to have a quiz`() {
        val noQuiz = resource("issue-9/edition.html").substringBefore("<div class=\"quiz\">") + "</div>"
        val json = resource("issue-9/edition.json").replace("\"quiz\": {\"id\": \"q9\", \"type\": \"open\", \"count\": 2, \"challenge\": true}", "\"quiz\": null")
        val r = EditionParser.parse(json, noQuiz) as ParseResult.Success
        assertTrue(r.edition.questions.isEmpty())
        assertTrue(r.edition.warnings.none { "quiz" in it })
    }

    @Test
    fun `warns when the catalog and the page disagree about the quiz`() {
        val json = resource("issue-9/edition.json").replace("\"count\": 2", "\"count\": 5")
        val r = EditionParser.parse(json, resource("issue-9/edition.html")) as ParseResult.Success
        assertTrue(r.edition.warnings.any { "Catalog says 5 questions" in it })
    }

    @Test
    fun `fails clearly on bad input and never throws`() {
        val badJson = EditionParser.parse("{not json", resource("issue-9/edition.html"))
        assertTrue(badJson is ParseResult.Failure)

        val badKind = EditionParser.parse(
            """{"id":"x-1","kind":"bulletin","n":1,"date":"2026-01-01","title":"T"}""",
            resource("issue-9/edition.html"),
        )
        assertTrue((badKind as ParseResult.Failure).reason.contains("bulletin"))

        val noWrap = EditionParser.parse(resource("issue-9/edition.json"), "<p>just a paragraph</p>")
        assertTrue((noWrap as ParseResult.Failure).reason.contains("no content"))

        val empty = EditionParser.parse(resource("issue-9/edition.json"), "")
        assertTrue(empty is ParseResult.Failure)
        assertNotNull(empty)
    }

    @Test
    fun `warnings never contain edition text`() {
        val all = issue.warnings + spotlight.warnings
        assertTrue(all.none { "quokkaquark" in it || "alpha text" in it })
    }
}
