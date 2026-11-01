package com.ofirpaz.digestdesk.core.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page runs edition content, so its messages are treated as untrusted input. */
class ReaderEventsTest {
    private fun parse(s: String) = ReaderEvents.parse(s)

    @Test
    fun `valid messages are understood`() {
        assertEquals(ReaderEvent.ShellReady, parse("""{"t":"shell"}"""))
        assertEquals(ReaderEvent.Ready("issue-5", 88), parse("""{"t":"ready","id":"issue-5","blocks":88}"""))
        assertEquals(
            ReaderEvent.Position("issue-5", 37, -12.5f, 0.42f),
            parse("""{"t":"anchor","id":"issue-5","block":37,"offset":-12.5,"progress":0.42}"""),
        )
        assertEquals(ReaderEvent.Link("https://arxiv.org/abs/2610.21376"), parse("""{"t":"link","url":"https://arxiv.org/abs/2610.21376"}"""))
        assertEquals(ReaderEvent.OpenEdition("issue-4"), parse("""{"t":"nav","id":"issue-4"}"""))
        assertEquals(ReaderEvent.Failed("issue-5", "load"), parse("""{"t":"error","id":"issue-5","what":"load"}"""))
    }

    @Test
    fun `unknown extra fields are ignored`() {
        assertEquals(ReaderEvent.ShellReady, parse("""{"t":"shell","future":true}"""))
    }

    @Test
    fun `garbage gives null and never throws`() {
        for (bad in listOf("", "not json", "[]", "null", "{", """{"t":1}""", """{"t":"nope"}""", """{}""", "\u0000", "\"shell\"")) {
            assertNull(bad, parse(bad))
        }
    }

    @Test
    fun `oversized messages are dropped`() {
        assertNull(parse("""{"t":"link","url":"https://a.example/${"x".repeat(9_000)}"}"""))
    }

    @Test
    fun `edition ids must be safe file names`() {
        for (id in listOf("../etc", "a/b", "", ".hidden", "x".repeat(65), "a b", "id\u0000")) {
            assertNull(id, parse("""{"t":"ready","id":${quote(id)},"blocks":5}"""))
            assertNull(id, parse("""{"t":"nav","id":${quote(id)}}"""))
        }
        assertNull(parse("""{"t":"ready","id":5,"blocks":5}"""))   // a number is not an id
    }

    @Test
    fun `numbers must be in range`() {
        assertNull(parse("""{"t":"ready","id":"a","blocks":-1}"""))
        assertNull(parse("""{"t":"ready","id":"a","blocks":100001}"""))
        assertNull(parse("""{"t":"anchor","id":"a","block":-3,"offset":0,"progress":0}"""))
        assertNull(parse("""{"t":"anchor","id":"a","block":1,"offset":0,"progress":1.5}"""))
        assertNull(parse("""{"t":"anchor","id":"a","block":1,"offset":0,"progress":-0.1}"""))
        assertNull(parse("""{"t":"anchor","id":"a","block":1,"offset":1e999,"progress":0}"""))
        assertNull(parse("""{"t":"anchor","id":"a","block":1.5,"offset":0,"progress":0}"""))
        assertNull(parse("""{"t":"anchor","id":"a","block":"3","offset":0,"progress":0}"""))
    }

    @Test
    fun `only plain web links may leave the app`() {
        for (url in listOf(
            "javascript:alert(1)", "file:///data/data/x", "content://x/y", "intent://x#Intent;end", "data:text/html,hi",
            "ftp://x.example/a", "//evil.example/a", "https:// spaced", "https://x.example/\u0000", "https://x.example/\nb",
            "HTTPS-ish", "", "https://" + "a".repeat(2_100),
        )) {
            assertFalse(url.take(40), ReaderEvents.isWebUrl(url))
            assertNull(url.take(40), parse("""{"t":"link","url":${quote(url)}}"""))
        }
        assertTrue(ReaderEvents.isWebUrl("https://arxiv.org/abs/2610.21376"))
        assertTrue(ReaderEvents.isWebUrl("http://example.org/a?b=c#d"))
        assertTrue(ReaderEvents.isWebUrl("HTTPS://EXAMPLE.ORG/"))
    }

    @Test
    fun `error text is capped and a bad id becomes null`() {
        val e = parse("""{"t":"error","id":"../x","what":"${"w".repeat(100)}"}""") as ReaderEvent.Failed
        assertNull(e.id)
        assertEquals(40, e.what.length)
    }

    private fun quote(s: String) = kotlinx.serialization.json.JsonPrimitive(s).toString()
}
