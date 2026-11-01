package com.ofirpaz.digestdesk.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSizesTest {
    @Test
    fun `steps move one size at a time`() {
        assertEquals(19f, TextSizes.step(18f, 1), 0f)
        assertEquals(17f, TextSizes.step(18f, -1), 0f)
        assertEquals(22f, TextSizes.step(20f, 1), 0f)
    }

    @Test
    fun `steps stop at the ends`() {
        assertEquals(TextSizes.STEPS.last(), TextSizes.step(TextSizes.STEPS.last(), 1), 0f)
        assertEquals(TextSizes.STEPS.first(), TextSizes.step(TextSizes.STEPS.first(), -1), 0f)
        assertFalse(TextSizes.canGrow(TextSizes.STEPS.last()))
        assertFalse(TextSizes.canShrink(TextSizes.STEPS.first()))
        assertTrue(TextSizes.canGrow(18f) && TextSizes.canShrink(18f))
    }

    @Test
    fun `an unlisted size snaps to the nearest step first`() {
        assertEquals(19f, TextSizes.step(18.4f, 1), 0f)   // nearest is 18, then one up
        assertEquals(26f, TextSizes.step(500f, -1), 0f)  // nearest is the largest step, then one down
    }

    @Test
    fun `default size follows the screen`() {
        assertEquals(18f, TextSizes.defaultFor(411), 0f)    // cover screen
        assertEquals(19f, TextSizes.defaultFor(840), 0f)    // inner screen
    }
}
