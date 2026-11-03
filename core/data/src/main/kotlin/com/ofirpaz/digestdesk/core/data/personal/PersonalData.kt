package com.ofirpaz.digestdesk.core.data.personal

import com.ofirpaz.digestdesk.core.data.DeskData
import com.ofirpaz.digestdesk.core.data.MergeCounts
import com.ofirpaz.digestdesk.core.model.EditionIds
import com.ofirpaz.digestdesk.core.model.ReadingRecord
import com.ofirpaz.digestdesk.core.security.PassphraseCrypto
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Everything personal that can leave the phone, and come back. */
public data class PersonalSnapshot(
    public val readings: List<ReadingRecord>,
    /** Preferences by name: text size, sidebar choices, and the profile text. Only [PersonalData.SETTING_KEYS]. */
    public val settings: Map<String, String>,
)

/** What an import would change, shown before anything is changed. */
public data class ImportPreview(public val readings: MergeCounts, public val settings: Int)

public class BadExportException(message: String) : Exception(message)

/**
 * Export and import of personal data. The zip uses the same JSON layout as the sync contract
 * (`user/reading/<edition-id>.json`, docs/04) plus `settings.json` and a small manifest, so the files are
 * readable and the format is not a secret. Tokens and API keys are never included.
 */
public class PersonalData(private val data: DeskData) {

    public suspend fun snapshot(): PersonalSnapshot {
        val settings = linkedMapOf<String, String>()
        for (key in SETTING_KEYS) data.preferences.observeString(key).first()?.let { settings[key] = it }
        return PersonalSnapshot(data.editions.readingRecords(), settings)
    }

    /** Builds the file. With a [passphrase] it is locked; without one it is a plain zip. */
    public suspend fun export(exportedAt: String, passphrase: CharArray? = null): ByteArray {
        val zip = PersonalDataCodec.toZip(snapshot(), exportedAt)
        return if (passphrase != null && passphrase.isNotEmpty()) PassphraseCrypto.encrypt(zip, passphrase) else zip
    }

    public suspend fun preview(snapshot: PersonalSnapshot): ImportPreview =
        ImportPreview(data.editions.previewReading(snapshot.readings), snapshot.settings.size)

    public suspend fun apply(snapshot: PersonalSnapshot): ImportPreview {
        val counts = data.editions.mergeReading(snapshot.readings)
        for ((key, value) in snapshot.settings) data.preferences.putString(key, value)
        return ImportPreview(counts, snapshot.settings.size)
    }

    public companion object {
        /** The preferences that belong to the person, not the device. */
        public val SETTING_KEYS: List<String> = listOf("reader.textSize", "layout.sidebar.portrait", "layout.sidebar.landscape", PROFILE_KEY)
        public const val PROFILE_KEY: String = "profile.text"
        public const val MAX_PROFILE_CHARS: Int = 24_000   // the profile is stored as JSON: four texts and the interests
    }
}

/** Turns a snapshot into a zip and back. Pure, so it is tested without a phone. */
public object PersonalDataCodec {
    private const val MAX_ENTRY_BYTES = 1L * 1024 * 1024
    private const val MAX_ENTRIES = 5_000
    private val json = Json { prettyPrint = true; prettyPrintIndent = "  " }
    private val readingPath = Regex("""user/reading/([A-Za-z0-9][A-Za-z0-9._-]{0,63})\.json""")

    public fun toZip(snapshot: PersonalSnapshot, exportedAt: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun entry(name: String, obj: JsonObject) {
                z.putNextEntry(ZipEntry(name)); z.write(json.encodeToString(JsonObject.serializer(), obj).toByteArray(Charsets.UTF_8)); z.closeEntry()
            }
            entry("manifest.json", buildJsonObject {
                put("schema", 1); put("app", "digest-desk"); put("exportedAt", exportedAt)
                put("readingCount", snapshot.readings.size); put("settingsCount", snapshot.settings.size)
            })
            for (r in snapshot.readings) {
                entry("user/reading/${r.editionId}.json", buildJsonObject {
                    put("schema", 1)
                    put("read", r.read)
                    put("readAt", r.readAt?.let { JsonPrimitive(it) } ?: JsonNull)
                    put("progress", r.progress)
                    if (r.anchorBlock != null) put("anchor", buildJsonObject { put("block", r.anchorBlock); put("offset", r.anchorOffset ?: 0f) })
                    put("updatedAt", r.updatedAt)
                })
            }
            entry("settings.json", buildJsonObject { put("schema", 1); snapshot.settings.forEach { (k, v) -> put(k, v) } })
        }
        return out.toByteArray()
    }

    /** Reads a zip made by [toZip]. Anything unexpected is skipped; a file that is not an export at all throws. */
    public fun fromZip(bytes: ByteArray): PersonalSnapshot {
        val readings = mutableListOf<ReadingRecord>()
        val settings = linkedMapOf<String, String>()
        var sawManifest = false
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                var n = 0
                while (true) {
                    val e = z.nextEntry ?: break
                    if (++n > MAX_ENTRIES) throw BadExportException("The file has too many entries")
                    val name = e.name.replace('\\', '/')
                    if (e.isDirectory) continue
                    val text = readCapped(z) ?: throw BadExportException("An entry is too large")
                    val obj = try { Json.parseToJsonElement(text).jsonObject } catch (_: Exception) { continue }
                    when {
                        name == "manifest.json" -> sawManifest = obj["app"]?.jsonPrimitive?.contentOrNull == "digest-desk"
                        name == "settings.json" -> for (key in PersonalData.SETTING_KEYS) {
                            obj[key]?.jsonPrimitive?.takeIf { it.isString }?.contentOrNull?.let { settings[key] = it.take(PersonalData.MAX_PROFILE_CHARS) }
                        }
                        else -> readingPath.matchEntire(name)?.let { m -> parseReading(m.groupValues[1], obj)?.let(readings::add) }
                    }
                }
            }
        } catch (e: BadExportException) {
            throw e
        } catch (_: Exception) {
            throw BadExportException("That file isn't a Digest Desk export")
        }
        if (!sawManifest) throw BadExportException("That file isn't a Digest Desk export")
        return PersonalSnapshot(readings, settings)
    }

    private fun parseReading(id: String, o: JsonObject): ReadingRecord? {
        if (!EditionIds.isValid(id)) return null
        val read = o["read"]?.jsonPrimitive?.takeIf { !it.isString }?.contentOrNull?.toBooleanStrictOrNull() ?: return null
        val rawProgress = o["progress"]
        val progress = (if (rawProgress == null) 0.0 else rawProgress.jsonPrimitive.takeIf { !it.isString }?.doubleOrNull)
            ?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: return null
        val updatedAt = o["updatedAt"]?.jsonPrimitive?.takeIf { it.isString }?.contentOrNull?.take(40) ?: return null
        val anchor = o["anchor"] as? JsonObject
        val block = anchor?.get("block")?.jsonPrimitive?.takeIf { !it.isString }?.intOrNull?.takeIf { it in 0..100_000 }
        val offset = anchor?.get("offset")?.jsonPrimitive?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() && it in -1_000_000.0..1_000_000.0 }
        return ReadingRecord(
            editionId = id, read = read, readAt = o["readAt"]?.jsonPrimitive?.takeIf { it.isString }?.contentOrNull?.take(40),
            progress = progress.toFloat(), anchorBlock = block, anchorOffset = if (block != null) offset?.toFloat() ?: 0f else null, updatedAt = updatedAt,
        )
    }

    private fun readCapped(z: ZipInputStream): String? {
        val out = ByteArrayOutputStream(); val buf = ByteArray(8192); var total = 0L
        while (true) {
            val n = z.read(buf); if (n < 0) break
            total += n; if (total > MAX_ENTRY_BYTES) return null
            out.write(buf, 0, n)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}
