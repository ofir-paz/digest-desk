package com.ofirpaz.digestdesk.core.reader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PathHandlersTest {
    private val asked = mutableListOf<String>()
    private fun handler(result: (String) -> String?) = EditionPathHandler { id -> asked += id; result(id) }

    @Test
    fun `an edition is served from memory with no caching`() {
        val r = handler { "<div>hello $it</div>" }.handle("issue-5.html")!!
        assertEquals(200, r.statusCode)
        assertEquals("text/html", r.mimeType)
        assertEquals("<div>hello issue-5</div>", r.data.readBytes().toString(Charsets.UTF_8))
        assertEquals("no-store", r.responseHeaders["Cache-Control"])
        assertEquals(listOf("issue-5"), asked)
    }

    @Test
    fun `paths that are not an edition id never reach the store`() {
        val h = handler { "x" }
        for (bad in listOf("../issue-5.html", "a/b.html", "issue-5", ".html", "issue-5.html.enc", "x".repeat(70) + ".html", "")) {
            assertEquals(bad, 404, h.handle(bad)!!.statusCode)
        }
        assertTrue("the store was never asked", asked.isEmpty())
    }

    @Test
    fun `a missing or unreadable edition is simply not found`() {
        assertEquals(404, handler { null }.handle("issue-5.html")!!.statusCode)
        val boom = handler { throw IllegalStateException("tampered file, secret detail") }.handle("issue-5.html")!!
        assertEquals(404, boom.statusCode)
        assertEquals("nothing about why leaks to the page", "", boom.data.readBytes().toString(Charsets.UTF_8))
    }

    @Test
    fun `only the listed fonts are served`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fonts = FontPathHandler(context.resources)
        for (name in FontPathHandler.FONTS.keys) {
            val r = fonts.handle(name)!!
            assertEquals(name, 200, r.statusCode)
            assertEquals("font/ttf", r.mimeType)
            assertTrue("$name is a real font file", r.data.readBytes().size > 50_000 || name.contains("mono") || name.contains("condensed"))
        }
        for (bad in listOf("../res/raw/x.ttf", "x.ttf", "", "source_serif_4", "source_serif_4.ttf/", "/etc/passwd")) {
            assertEquals(bad, 404, fonts.handle(bad)!!.statusCode)
        }
        assertNotNull(notFound())
        assertEquals(403, forbidden().statusCode)
    }

    @Test
    fun `the page's font list matches the fonts the stylesheet asks for`() {
        val css = repoFile("$readerAssets/reader.css").readText()
        val wanted = Regex("""url\(/fonts/([a-z0-9_.]+)\)""").findAll(css).map { it.groupValues[1] }.toSet()
        assertEquals(wanted, FontPathHandler.FONTS.keys)
    }
}
