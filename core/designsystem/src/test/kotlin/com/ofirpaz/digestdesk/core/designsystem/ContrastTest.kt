package com.ofirpaz.digestdesk.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** docs/03-design.md: "Text needs at least 4.5:1" for every theme. */
class ContrastTest {
    private val themes = mapOf(
        "light" to Palettes.Light,
        "dark" to Palettes.Dark,
        "true black" to Palettes.TrueBlack,
        "sepia" to Palettes.Sepia,
    )

    @Test
    fun `contrast ratio matches known values`() {
        assertEquals(21.0, contrastRatio(0x000000, 0xFFFFFF), 0.001)
        assertEquals(1.0, contrastRatio(0x123456, 0x123456), 0.001)
        // WCAG's classic example: #767676 on white is just over 4.5.
        assertEquals(4.54, contrastRatio(0x767676, 0xFFFFFF), 0.01)
    }

    @Test
    fun `every text pair meets 4_5 to 1 in every theme`() {
        val failures = mutableListOf<String>()
        for ((theme, p) in themes) {
            val pairs = mapOf(
                "ink on bg" to (p.ink to p.bg),
                "ink on surface" to (p.ink to p.surface),
                "muted on bg" to (p.muted to p.bg),
                "muted on surface" to (p.muted to p.surface),
                "muted on chrome" to (p.muted to p.chrome),
                "accent on bg" to (p.accent to p.bg),
                "accent on surface" to (p.accent to p.surface),
                "accent on accentSoft" to (p.accent to p.accentSoft),
                "onAccent on accent" to (p.onAccent to p.accent),
                "ok on okBg" to (p.ok to p.okBg),
                "bad on badBg" to (p.bad to p.badBg),
                "warn on warnBg" to (p.warn to p.warnBg),
                "you on surface" to (p.you to p.surface),
                "angle on surface" to (p.angle to p.surface),
            )
            for ((label, pair) in pairs) {
                val ratio = contrastRatio(pair.first, pair.second)
                if (ratio < 4.5) failures += "$theme: $label = ${"%.2f".format(ratio)}"
            }
        }
        assertTrue("Below 4.5:1:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    @Test
    fun `chart series are distinguishable from the background`() {
        // Non-text graphics need 3:1 (WCAG 1.4.11).
        for ((theme, p) in themes) {
            for ((i, s) in p.series.withIndex()) {
                val ratio = contrastRatio(s, p.surface)
                assertTrue("$theme series ${i + 1} = ${"%.2f".format(ratio)}", ratio >= 3.0)
            }
        }
    }
}
