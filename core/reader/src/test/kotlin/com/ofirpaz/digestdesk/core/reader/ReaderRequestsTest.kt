package com.ofirpaz.digestdesk.core.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderRequestsTest {
    @Test
    fun `only https to the app's own address is allowed`() {
        assertTrue(ReaderOrigin.isAllowed("https", "appassets.androidplatform.net"))
        assertFalse(ReaderOrigin.isAllowed("http", "appassets.androidplatform.net"))
        assertFalse(ReaderOrigin.isAllowed("https", "evil.example"))
        assertFalse(ReaderOrigin.isAllowed("https", "appassets.androidplatform.net.evil.example"))
        assertFalse(ReaderOrigin.isAllowed("https", "evilappassets.androidplatform.net"))
        assertFalse(ReaderOrigin.isAllowed("file", null))
        assertFalse(ReaderOrigin.isAllowed("data", null))
        assertFalse(ReaderOrigin.isAllowed(null, null))
        assertFalse(ReaderOrigin.isAllowed("https", null))
    }

    @Test
    fun `edition paths name an edition or nothing`() {
        assertEquals("issue-5", ReaderOrigin.editionIdFromPath("issue-5.html"))
        assertEquals("spotlight-12", ReaderOrigin.editionIdFromPath("spotlight-12.html"))
        for (bad in listOf("", ".html", "../x.html", "a/b.html", "issue-5", "issue-5.htm", "issue-5.html.enc", "issue-5.html/", "%2e%2e.html", "a b.html")) {
            assertNull(bad, ReaderOrigin.editionIdFromPath(bad))
        }
    }

    @Test
    fun `the shell lives under the same origin`() {
        assertTrue(ReaderOrigin.SHELL_URL.startsWith(ReaderOrigin.ORIGIN + "/"))
    }
}
