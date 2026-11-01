package com.ofirpaz.digestdesk.core.reader

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Where to put the reader on load: a block number and how far its top edge sits from the top of the screen. */
public data class ReaderAnchor(public val block: Int, public val offset: Float)

/** A neighbouring edition shown at the end of the page. */
public data class ReaderNeighbour(public val id: String, public val label: String, public val title: String)

public data class ReaderNav(public val older: ReaderNeighbour?, public val newer: ReaderNeighbour?)

/**
 * Builds the JavaScript the app runs in the reader page. Every value is passed as a JSON literal, never
 * glued into code as text, so an edition title with quotes, backslashes or `</script>` stays plain data.
 */
public object ReaderScript {
    public fun load(id: String, anchor: ReaderAnchor?, nav: ReaderNav?): String {
        val options = buildJsonObject {
            if (anchor != null) put("anchor", buildJsonObject { put("block", anchor.block); put("offset", anchor.offset) })
            if (nav != null) put("nav", navJson(nav))
        }
        return call("load", JsonPrimitive(id), options)
    }

    public fun setTheme(vars: Map<String, String>): String =
        call("setTheme", JsonObject(vars.mapValues { JsonPrimitive(it.value) }))

    public fun setFontSize(px: Float): String = call("setFontSize", JsonPrimitive(px))

    public fun setMeasure(css: String): String = call("setMeasure", JsonPrimitive(css))

    public fun setInsets(top: Float, bottom: Float, left: Float, right: Float): String = call(
        "setInsets",
        buildJsonObject { put("top", top); put("bottom", bottom); put("left", left); put("right", right) },
    )

    public fun setNav(nav: ReaderNav?): String = call("setNav", if (nav == null) JsonNull else navJson(nav))

    public fun scrollToBlock(index: Int): String = call("scrollToBlock", JsonPrimitive(index))

    public fun setExtras(extras: JsonObject): String = call("setExtras", extras)

    public fun setHelpers(helpers: JsonObject): String = call("setHelpers", helpers)

    public fun speakAt(index: Int): String = call("speakAt", JsonPrimitive(index))

    public const val SENTENCES: String = "window.DeskReader && window.DeskReader.sentences ? window.DeskReader.sentences() : '[]'"

    public const val SPEAK_END: String = "window.DeskReader && window.DeskReader.speakEnd && window.DeskReader.speakEnd();"

    private fun navJson(nav: ReaderNav): JsonObject = buildJsonObject {
        put("older", nav.older?.let(::neighbour) ?: JsonNull)
        put("newer", nav.newer?.let(::neighbour) ?: JsonNull)
    }

    private fun neighbour(n: ReaderNeighbour): JsonObject = buildJsonObject {
        put("id", n.id); put("label", n.label); put("title", n.title)
    }

    private fun call(function: String, vararg args: kotlinx.serialization.json.JsonElement): String =
        "window.DeskReader && window.DeskReader.$function(${args.joinToString(", ") { literal(it) }});"

    /**
     * JSON is almost valid JavaScript. The exceptions are the line and paragraph separators U+2028 and
     * U+2029, which older engines reject inside a string; they are escaped.
     */
    internal fun literal(element: kotlinx.serialization.json.JsonElement): String =
        element.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
}
