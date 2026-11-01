package com.ofirpaz.digestdesk.core.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Reading positions are saved as block numbers by the reader page and interpreted against the importer's
 * numbering. If the two rules ever differ, a saved position would land on the wrong paragraph.
 */
class ReaderSelectorParityTest {
    @Test
    fun `reader js and the importer count reading blocks with the same rule`() {
        var dir: File? = File("").absoluteFile
        while (dir != null && !File(dir, "settings.gradle.kts").exists()) dir = dir.parentFile
        val js = File(checkNotNull(dir), "core/reader/src/main/assets/reader/reader.js").readText()

        val declaration = js.substringAfter("var BLOCK_SELECTOR =").substringBefore(";\n")
        val fromJs = Regex("""'((?:[^'\\]|\\.)*)'""").findAll(declaration).joinToString("") { it.groupValues[1] }

        assertTrue("found the selector in reader.js", fromJs.length > 100)
        assertEquals(EditionParser.BLOCK_SELECTOR, fromJs)
    }
}
