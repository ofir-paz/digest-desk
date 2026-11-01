package com.ofirpaz.digestdesk.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchQueryTest {
    @Test
    fun `words become lowercase prefix terms that must all match`() {
        assertEquals("bits* net*", SearchQuery.toMatch("Bits  NET"))
    }

    @Test
    fun `nothing searchable means no filter`() {
        assertNull(SearchQuery.toMatch(""))
        assertNull(SearchQuery.toMatch("   "))
        assertNull(SearchQuery.toMatch("\"()*-:^"))
    }

    @Test
    fun `operators and punctuation cannot reach the query language`() {
        // Uppercase AND/OR/NOT/NEAR are operators in full-text syntax; lowercasing defuses them.
        assertEquals("a* and* b*", SearchQuery.toMatch("a AND b"))
        assertEquals("not* x*", SearchQuery.toMatch("NOT x"))
        assertEquals("near* y*", SearchQuery.toMatch("NEAR y"))
        assertEquals("quoted* phrase*", SearchQuery.toMatch("\"quoted phrase\""))
        assertEquals("col* x*", SearchQuery.toMatch("col:x*")) // column filters and wildcards are dropped
        assertEquals("a* or* b*", SearchQuery.toMatch("a OR (b)"))
    }

    @Test
    fun `non english letters and digits are kept`() {
        assertEquals("שלום* 2606* 31282*", SearchQuery.toMatch("שלום 2606.31282"))
        assertEquals("café*", SearchQuery.toMatch("Café"))
    }

    @Test
    fun `the number of terms is capped`() {
        assertEquals(8, SearchQuery.toMatch((1..20).joinToString(" ") { "w$it" })!!.split(" ").size)
    }
}
