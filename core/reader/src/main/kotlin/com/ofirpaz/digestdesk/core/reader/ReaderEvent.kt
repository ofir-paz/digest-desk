package com.ofirpaz.digestdesk.core.reader

import com.ofirpaz.digestdesk.core.model.EditionIds
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Something the reader page told the app. The page runs edition content, so every field is checked. */
public sealed interface ReaderEvent {
    /** The page is ready for commands. */
    public data object ShellReady : ReaderEvent

    /** An edition is in place and its saved position, if any, has been restored. */
    public data class Ready(public val id: String, public val blocks: Int) : ReaderEvent

    /** Where the reader is: the first block still on screen and where its top edge is. */
    public data class Position(
        public val id: String,
        public val block: Int,
        public val offset: Float,
        /** 0.0 at the top to 1.0 at the end. */
        public val progress: Float,
    ) : ReaderEvent

    /** An external web link was tapped. Only http and https ever get here. */
    public data class Link(public val url: String) : ReaderEvent

    /** The reader asked for another edition (older or newer). */
    public data class OpenEdition(public val id: String) : ReaderEvent

    public data class Failed(public val id: String?, public val what: String) : ReaderEvent

    /** Android's web view process died. The screen should rebuild the reader. */
    public data object RendererGone : ReaderEvent
}

public object ReaderEvents {
    private const val MAX_MESSAGE_CHARS = 8_192
    private const val MAX_URL_CHARS = 2_048
    private const val MAX_BLOCKS = 100_000

    /** Parses a message from the page. Anything unexpected or out of range gives null, never an exception. */
    public fun parse(text: String): ReaderEvent? {
        if (text.length > MAX_MESSAGE_CHARS) return null
        val o = try {
            Json.parseToJsonElement(text).jsonObject
        } catch (_: Exception) {
            return null
        }
        return try {
            when (o.string("t")) {
                "shell" -> ReaderEvent.ShellReady
                "ready" -> ReaderEvent.Ready(o.editionId() ?: return null, o.int("blocks", 0, MAX_BLOCKS) ?: return null)
                "anchor" -> ReaderEvent.Position(
                    id = o.editionId() ?: return null,
                    block = o.int("block", 0, MAX_BLOCKS) ?: return null,
                    offset = o.double("offset", -1_000_000.0, 1_000_000.0)?.toFloat() ?: return null,
                    progress = o.double("progress", 0.0, 1.0)?.toFloat() ?: return null,
                )
                "link" -> o.string("url")?.takeIf { isWebUrl(it) }?.let { ReaderEvent.Link(it) }
                "nav" -> ReaderEvent.OpenEdition(o.editionId() ?: return null)
                "error" -> ReaderEvent.Failed(o.string("id")?.takeIf(EditionIds::isValid), o.string("what")?.take(40) ?: "unknown")
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Only plain web links may leave the app. No `javascript:`, `file:`, `intent:` or `content:`. */
    public fun isWebUrl(url: String): Boolean {
        if (url.length > MAX_URL_CHARS) return false
        val lower = url.lowercase()
        return (lower.startsWith("https://") || lower.startsWith("http://")) && url.none { it.isISOControl() || it == ' ' }
    }

    private fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.takeIf { it.isString }?.contentOrNull
    private fun JsonObject.editionId(): String? = string("id")?.takeIf(EditionIds::isValid)
    // Numbers must be JSON numbers: the library would happily read the string "3" as 3, and we don't.
    private fun JsonObject.int(key: String, min: Int, max: Int): Int? =
        this[key]?.jsonPrimitive?.takeIf { !it.isString }?.intOrNull?.takeIf { it in min..max }
    private fun JsonObject.double(key: String, min: Double, max: Double): Double? =
        this[key]?.jsonPrimitive?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() && it in min..max }
}
