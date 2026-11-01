package com.ofirpaz.digestdesk.core.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderScriptTest {
    private val nasty = "He said \"hi\" \\ </script><script>alert(1)</script> ' \n     end"

    @Test
    fun `a title with quotes, backslashes and script tags stays plain data`() {
        val js = ReaderScript.load("issue-5", ReaderAnchor(3, -2.5f), ReaderNav(ReaderNeighbour("issue-4", "Issue 4", nasty), null))
        assertFalse("line separators are escaped", js.contains(' ') || js.contains(' '))
        assertFalse("no raw newline can end the statement early", js.contains('\n'))
        // The second argument is JSON: pull it out and check the nasty title comes back exactly.
        val json = js.substringAfter("DeskReader.load(\"issue-5\", ").removeSuffix(");")
        val options = Json.parseToJsonElement(json).jsonObject
        val title = options["nav"]!!.jsonObject["older"]!!.jsonObject["title"]!!.jsonPrimitive.content
        assertEquals(nasty, title)
        assertEquals(JsonNull, options["nav"]!!.jsonObject["newer"])
        assertEquals(3, options["anchor"]!!.jsonObject["block"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun `commands call the page only if it exists`() {
        assertTrue(ReaderScript.scrollToBlock(7).startsWith("window.DeskReader && window.DeskReader.scrollToBlock(7)"))
        assertEquals("window.DeskReader && window.DeskReader.setFontSize(19.5);", ReaderScript.setFontSize(19.5f))
        assertEquals("window.DeskReader && window.DeskReader.setNav(null);", ReaderScript.setNav(null))
    }

    @Test
    fun `theme and insets are sent as objects`() {
        val theme = ReaderScript.setTheme(mapOf("--bg" to "#101010", "--serif" to "\"Source Serif 4\", serif"))
        val obj = Json.parseToJsonElement(theme.substringAfter("setTheme(").removeSuffix(");")) as JsonObject
        assertEquals("\"Source Serif 4\", serif", obj["--serif"]!!.jsonPrimitive.content)
        assertTrue(ReaderScript.setInsets(96f, 34f, 0f, 0f).contains("\"top\":96.0"))
    }

    @Test
    fun `literal escapes only what must be escaped`() {
        assertEquals("\"a\\u2028b\"", ReaderScript.literal(JsonPrimitive("a b")))
    }
}
