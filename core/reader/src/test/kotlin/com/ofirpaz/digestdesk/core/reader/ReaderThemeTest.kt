package com.ofirpaz.digestdesk.core.reader

import com.ofirpaz.digestdesk.core.designsystem.Palettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderThemeTest {
    @Test
    fun `colors become css hex`() {
        assertEquals("#1e5a96", ReaderTheme.hex(0x1E5A96))
        assertEquals("#000000", ReaderTheme.hex(0))
        assertEquals("#0000ff", ReaderTheme.hex(0xFF0000FF.toInt() and 0xFFFFFF))
    }

    @Test
    fun `dark and light themes announce their scheme`() {
        assertEquals("dark", ReaderTheme.cssVars(Palettes.Dark)["color-scheme"])
        assertEquals("light", ReaderTheme.cssVars(Palettes.Light)["color-scheme"])
        assertEquals("light", ReaderTheme.cssVars(Palettes.Sepia)["color-scheme"])
    }

    @Test
    fun `the app sets exactly the colors the stylesheet declares`() {
        val css = repoFile("$readerAssets/reader.css").readText()
        val rootBlock = css.substringAfter(":root{").substringBefore("\n}")
        val declared = Regex("""(--[a-z0-9-]+):""").findAll(rootBlock).map { it.groupValues[1] }.toSet()
        // Not colors: the app sets these through other commands (text size, width, insets) or leaves them be.
        val notColors = setOf("--serif", "--label", "--mono", "--ed-fs", "--measure", "--ease")
        val colors = declared - notColors
        val sent = ReaderTheme.cssVars(Palettes.Light).keys - "color-scheme"
        assertEquals("declared in reader.css but never set by the app", emptySet<String>(), colors - sent)
        assertEquals("set by the app but unused by reader.css", emptySet<String>(), sent - colors)
        assertTrue(colors.size > 15)
    }

    @Test
    fun `every theme sets every variable`() {
        val keys = ReaderTheme.cssVars(Palettes.Light).keys
        for (p in listOf(Palettes.Dark, Palettes.Sepia, Palettes.TrueBlack)) assertEquals(keys, ReaderTheme.cssVars(p).keys)
    }
}
