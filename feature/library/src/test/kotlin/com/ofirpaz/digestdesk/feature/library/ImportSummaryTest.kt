package com.ofirpaz.digestdesk.feature.library

import com.ofirpaz.digestdesk.core.data.importer.ImportReport
import org.junit.Assert.assertEquals
import org.junit.Test

class ImportSummaryTest {
    @Test
    fun `successes read as plain sentences`() {
        assertEquals("Added 5 editions", ImportReport(5, 0, 0, emptyList()).summary())
        assertEquals("Added 1 edition", ImportReport(1, 0, 0, emptyList()).summary())
        assertEquals("Added 2 editions, updated 1, 3 already up to date", ImportReport(2, 1, 3, emptyList()).summary())
        assertEquals("Updated 1", ImportReport(0, 1, 0, emptyList()).summary())
        assertEquals("5 already up to date", ImportReport(0, 0, 5, emptyList()).summary())
    }

    @Test
    fun `failures are mentioned without drowning the good news`() {
        assertEquals(
            "Added 1 edition. 2 couldn't be imported: a: needs both edition.json and edition.html",
            ImportReport(1, 0, 0, listOf("a: needs both edition.json and edition.html", "b: Invalid edition id")).summary(),
        )
        assertEquals("That file isn't a valid zip", ImportReport(0, 0, 0, listOf("That file isn't a valid zip")).summary())
        assertEquals("x: bad (and 1 more)", ImportReport(0, 0, 0, listOf("x: bad", "y: bad")).summary())
    }

    @Test
    fun `an empty report says so`() {
        assertEquals("Nothing to import", ImportReport(0, 0, 0, emptyList()).summary())
    }
}
