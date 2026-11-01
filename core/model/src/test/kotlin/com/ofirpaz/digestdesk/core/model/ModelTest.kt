package com.ofirpaz.digestdesk.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaperKeyTest {
    @Test
    fun `arxiv papers use the arxiv id`() {
        assertEquals("arxiv:2606.31282", PaperKey.of("2606.31282", "https://arxiv.org/abs/2606.31282", "Anything"))
    }

    @Test
    fun `other papers use a slug of the url without the scheme`() {
        assertEquals(
            "web:already-clean.goodfire.com",
            PaperKey.of("", "https://already-clean.goodfire.com/", "Neural Networks Are Already Clean"),
        )
        assertEquals("web:example.org-a-b-c", PaperKey.of("", "http://example.org/a b/c?", "T"))
    }

    @Test
    fun `slug falls back to the title and is capped at 120 characters`() {
        assertEquals("web:A-Title-With-Spaces", PaperKey.of("", "", "A Title With Spaces"))
        assertEquals(120 + "web:".length, PaperKey.of("", "https://x.org/" + "a".repeat(300), "T").length)
        assertEquals("web:paper", PaperKey.of("", "", ""))
    }

    @Test
    fun `file key matches the contract examples`() {
        assertEquals("arxiv-2606.31282", PaperKey.fileKey("arxiv:2606.31282"))
        assertEquals("arxiv-hep-th_9901001", PaperKey.fileKey("arxiv:hep-th/9901001"))
        assertEquals("web-a_b", PaperKey.fileKey("web:a/b"))
    }

    @Test
    fun `arxivFrom reads abs and pdf links only`() {
        assertEquals("2610.21376", PaperKey.arxivFrom("https://arxiv.org/abs/2610.21376"))
        assertEquals("2610.21376", PaperKey.arxivFrom("https://arxiv.org/pdf/2610.21376v2"))
        assertEquals("", PaperKey.arxivFrom("https://example.com/abs/2610.21376"))
        assertEquals("", PaperKey.arxivFrom(null))
    }

    @Test
    fun `title helpers`() {
        assertEquals("does compression imply generalization", PaperKey.normalizeTitle("Does Compression Imply Generalization?"))
        assertEquals("Revisiting the Volume Hypothesis", PaperKey.stripNumbering("1. Revisiting the Volume Hypothesis"))
        assertEquals("No number", PaperKey.stripNumbering("No number"))
    }
}

class EditionJsonTest {
    @Test
    fun `reads a catalog entry and ignores unknown fields`() {
        val json = """
        {"schema":1,"id":"issue-5","kind":"issue","n":5,"date":"2026-10-29","title":"T","dek":"D",
         "rt":"10 min · 19 min with all deep sections","file":"edition.html",
         "papers":[{"title":"P","authors":"A, B","url":"https://arxiv.org/abs/2610.21376","arxiv":"2610.21376",
                    "slot":"ACCEPTED","field":"F","venue":"V","role":"deep","somethingNew":42}],
         "quiz":{"id":"q5","type":"open","count":3,"challenge":true},
         "also":["x"],"dyk":"d","audience":"all","request":null,"createdAt":"2026-10-29T06:00:00Z",
         "aFieldFromTheFuture":{"nested":true}}
        """
        val e = ContractJson.parseEdition(json)
        assertEquals("issue-5", e.id)
        assertEquals(5, e.n)
        assertEquals("2610.21376", e.papers.single().arxiv)
        assertEquals("q5", e.quiz?.id)
        assertNull(e.request)
    }

    @Test
    fun `optional fields have defaults`() {
        val e = ContractJson.parseEdition("""{"id":"spotlight-1","kind":"spotlight","n":1,"date":"2026-11-02","title":"T"}""")
        assertEquals("all", e.audience)
        assertEquals("edition.html", e.file)
        assertNull(e.quiz)
        assertTrue(e.papers.isEmpty())
    }

    @Test
    fun `kinds map from the wire value`() {
        assertEquals(EditionKind.Issue, EditionKind.fromWire("issue"))
        assertEquals(EditionKind.Spotlight, EditionKind.fromWire("spotlight"))
        assertNull(EditionKind.fromWire("bulletin"))
    }

    @Test
    fun `reading time parses both numbers`() {
        assertEquals(ReadingTime(8, 15), ReadingTime.parse("8 min · 15 min with all deep sections"))
        assertEquals(ReadingTime(6, null), ReadingTime.parse("6 min"))
        assertNull(ReadingTime.parse("quick read"))
    }
}

class LibraryLabelsTest {
    private fun edition(kind: EditionKind, n: Int, date: String) = LibraryEdition(
        id = "x", kind = kind, number = n, date = date, title = "T", dek = "D", visibleMinutes = 5, fullMinutes = 9,
        read = false, progress = 0f, quizType = null, audience = "all",
    )

    @Test
    fun `kicker shows kind number and day`() {
        assertEquals("ISSUE 5 · THU 29 OCT", edition(EditionKind.Issue, 5, "2026-10-29").kicker)
        assertEquals("SPOTLIGHT 1 · MON 2 NOV", edition(EditionKind.Spotlight, 1, "2026-11-02").kicker)
    }

    @Test
    fun `odd dates do not crash`() {
        assertEquals("ISSUE 1 · not-a-date", edition(EditionKind.Issue, 1, "not-a-date").kicker)
    }

    @Test
    fun `edition ids are checked`() {
        assertTrue(EditionIds.isValid("issue-5"))
        assertTrue(EditionIds.isValid("spotlight-12"))
        for (bad in listOf("", "../x", "a/b", ".x", "-x", "a b", "x".repeat(65))) assertTrue(bad, !EditionIds.isValid(bad))
    }
}
