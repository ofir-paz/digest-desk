package com.ofirpaz.digestdesk.feature.reader

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Reading helpers and their settings. All off by default. [enabled] is the quick toggle in the top bar: off
 * means plain reading, without forgetting how the helpers are set. Stored encrypted on the phone only.
 */
public data class ReadingPrefs(
    val enabled: Boolean = true,
    val preset: String = "off",
    val font: String = "serif",
    val lineHeight: Float = 1.6f,
    val letter: Float = 0f,
    val word: Float = 0f,
    val para: Float = 0.5f,
    val wide: Boolean = false,
    val tint: String = "none",
    val tintStrength: Int = 60,
    val ruler: Boolean = false,
    val rulerLines: Int = 2,
    val rulerDim: Int = 45,
    val rulerPos: Int = 40,
    val spotlight: Boolean = false,
    val spotDim: Int = 60,
    val bold: Boolean = false,
    val boldStrength: Int = 40,
    val sections: Boolean = false,
    val timer: Boolean = false,
    val timerMinutes: Int = 15,
    val distractionFree: Boolean = false,
    val speechRate: Float = 1f,
) {
    /** True if anything differs from plain reading. */
    val anyOn: Boolean get() = this.copy(enabled = true, preset = "off", speechRate = 1f) != ReadingPrefs()

    /** What the page gets. With the quick toggle off, plain reading. */
    public fun toPage(): JsonObject = if (!enabled) JsonObject(emptyMap()) else buildJsonObject {
        put("font", font)
        put("lineHeight", lineHeight); put("letter", letter); put("word", word); put("para", para)
        if (tint != "none") { put("tint", tint); put("tintStrength", tintStrength) }
        if (ruler) put("ruler", buildJsonObject { put("on", true); put("lines", rulerLines); put("dim", rulerDim); put("pos", rulerPos) })
        if (spotlight) put("spotlight", buildJsonObject { put("on", true); put("dim", spotDim); put("pos", rulerPos) })
        if (bold) put("bold", buildJsonObject { put("on", true); put("strength", boldStrength) })
        if (sections) put("sections", buildJsonObject { put("on", true) })
    }

    val measure: String get() = if (enabled && wide) "62rem" else "40rem"

    public fun toJson(): JsonObject = buildJsonObject {
        put("enabled", enabled); put("preset", preset); put("font", font)
        put("lineHeight", lineHeight); put("letter", letter); put("word", word); put("para", para); put("wide", wide)
        put("tint", tint); put("tintStrength", tintStrength)
        put("ruler", ruler); put("rulerLines", rulerLines); put("rulerDim", rulerDim); put("rulerPos", rulerPos)
        put("spotlight", spotlight); put("spotDim", spotDim)
        put("bold", bold); put("boldStrength", boldStrength); put("sections", sections)
        put("timer", timer); put("timerMinutes", timerMinutes); put("distractionFree", distractionFree)
        put("speechRate", speechRate)
    }

    public companion object {
        public val FONTS: List<Pair<String, String>> = listOf(
            "serif" to "Source Serif", "atkinson" to "Atkinson Hyperlegible", "lexend" to "Lexend",
            "dyslexic" to "OpenDyslexic", "plex" to "IBM Plex Sans",
        )
        public val TINTS: List<Pair<String, String>> = listOf(
            "none" to "None", "cream" to "Cream", "sepia" to "Sepia", "blue" to "Soft blue", "green" to "Soft green", "gray" to "Gray",
        )
        public val PRESETS: List<Pair<String, String>> = listOf(
            "off" to "Off", "calm" to "Calm", "focus" to "Focus", "deep" to "Deep focus", "listen" to "Listen",
        )

        /** A preset applied over [from], keeping font, read-aloud speed and the timer length. */
        public fun preset(name: String, from: ReadingPrefs): ReadingPrefs {
            val base = ReadingPrefs(font = from.font, speechRate = from.speechRate, timerMinutes = from.timerMinutes, wide = from.wide)
            return when (name) {
                "calm" -> base.copy(preset = name, lineHeight = 1.8f, letter = 0.02f, word = 0.06f, para = 1f, tint = "cream", tintStrength = 70)
                "focus" -> base.copy(preset = name, lineHeight = 1.8f, para = 1f, ruler = true, spotlight = true)
                "deep" -> base.copy(preset = name, sections = true, ruler = true, timer = true, distractionFree = true)
                "listen" -> base.copy(preset = name)
                else -> base.copy(preset = "off")
            }
        }

        public fun fromJson(text: String?): ReadingPrefs {
            val o = try { text?.let { Json.parseToJsonElement(it) as? JsonObject } } catch (_: Exception) { null } ?: return ReadingPrefs()
            fun b(k: String, d: Boolean) = (o[k] as? JsonPrimitive)?.booleanOrNull ?: d
            fun f(k: String, d: Float) = (o[k] as? JsonPrimitive)?.floatOrNull ?: d
            fun i(k: String, d: Int) = (o[k] as? JsonPrimitive)?.intOrNull ?: d
            fun s(k: String, d: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: d
            val d = ReadingPrefs()
            return ReadingPrefs(
                enabled = b("enabled", d.enabled), preset = s("preset", d.preset), font = s("font", d.font),
                lineHeight = f("lineHeight", d.lineHeight), letter = f("letter", d.letter), word = f("word", d.word),
                para = f("para", d.para), wide = b("wide", d.wide), tint = s("tint", d.tint), tintStrength = i("tintStrength", d.tintStrength),
                ruler = b("ruler", d.ruler), rulerLines = i("rulerLines", d.rulerLines), rulerDim = i("rulerDim", d.rulerDim), rulerPos = i("rulerPos", d.rulerPos),
                spotlight = b("spotlight", d.spotlight), spotDim = i("spotDim", d.spotDim),
                bold = b("bold", d.bold), boldStrength = i("boldStrength", d.boldStrength), sections = b("sections", d.sections),
                timer = b("timer", d.timer), timerMinutes = i("timerMinutes", d.timerMinutes), distractionFree = b("distractionFree", d.distractionFree),
                speechRate = f("speechRate", d.speechRate),
            )
        }
    }
}
