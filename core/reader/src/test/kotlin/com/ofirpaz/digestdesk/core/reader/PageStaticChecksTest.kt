package com.ofirpaz.digestdesk.core.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks on the page's own files, so a careless future edit can't quietly add a way to reach the network. */
class PageStaticChecksTest {
    private val js = repoFile("$readerAssets/reader.js").readText()
    private val html = repoFile("$readerAssets/reader.html").readText()
    private val css = repoFile("$readerAssets/reader.css").readText()

    @Test
    fun `reader js makes one kind of request and uses no other channel`() {
        val fetches = Regex("""fetch\(([^)]*)""").findAll(js).map { it.groupValues[1] }.toList()
        assertEquals("one fetch call", 1, fetches.size)
        assertTrue("it is the edition on our own origin", fetches.single().trimStart().startsWith("'/edition/'"))
        for (banned in listOf("XMLHttpRequest", "WebSocket", "sendBeacon", "importScripts", "EventSource", "eval(", "new Function", "document.write", "postMessage(msg", "window.open", "location.href", "location.assign", "location.replace")) {
            assertFalse("reader.js must not use $banned", js.contains(banned))
        }
    }

    @Test
    fun `the page's security policy only allows its own origin`() {
        val csp = Regex("""Content-Security-Policy" content="([^"]*)"""").find(html)!!.groupValues[1]
        assertTrue("default deny", csp.contains("default-src 'none'"))
        assertTrue(csp.contains("connect-src 'self'"))
        assertTrue(csp.contains("object-src 'none'"))
        assertFalse("no eval", csp.contains("unsafe-eval"))
        assertFalse("no wildcard or remote sources", Regex("""https?:|\*""").containsMatchIn(csp))
    }

    @Test
    fun `the stylesheet never loads anything from elsewhere`() {
        val urls = Regex("""url\(([^)]*)\)""").findAll(css).map { it.groupValues[1].trim('"', '\'') }.toList()
        assertTrue(urls.isNotEmpty())
        assertTrue("only app fonts: $urls", urls.all { it.startsWith("/fonts/") || it.matches(Regex("fonts/[a-z0-9-]+\\.woff2")) || it.startsWith("data:image/svg+xml;utf8,<svg") })
        assertFalse("no @import", css.contains("@import"))
    }

    @Test
    fun `the shell loads only its own scripts and styles`() {
        val srcs = Regex("""(?:src|href)="([^"]*)"""").findAll(html).map { it.groupValues[1] }.toList()
        assertTrue(srcs.all { !it.contains("://") && !it.startsWith("//") })
        assertEquals(setOf("reader.css", "charts.js", "reader.js", "desk.js"), srcs.toSet())
    }
}
