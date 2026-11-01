package com.ofirpaz.digestdesk.core.data.personal

import com.ofirpaz.digestdesk.core.model.ReadingRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PersonalDataCodecTest {
    private val r1 = ReadingRecord("issue-5", true, "2026-11-01T10:00:00Z", 0.97f, 37, -12.5f, "2026-11-01T10:00:00Z")
    private val r2 = ReadingRecord("issue-4", false, null, 0.2f, null, null, "2026-10-30T08:00:00Z")
    private val snap = PersonalSnapshot(listOf(r1, r2), mapOf("reader.textSize" to "20.0", "profile.text" to "I study deep-learning theory."))

    private fun zip(vararg e: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> for ((n, t) in e) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
        return out.toByteArray()
    }
    private val manifest = "manifest.json" to """{"schema":1,"app":"digest-desk"}"""

    @Test
    fun `an export reads back exactly`() {
        val back = PersonalDataCodec.fromZip(PersonalDataCodec.toZip(snap, "2026-11-01T12:00:00Z"))
        assertEquals(snap.readings.toSet(), back.readings.toSet())
        assertEquals(snap.settings, back.settings)
    }

    @Test
    fun `reading files use the data contract layout`() {
        val bytes = PersonalDataCodec.toZip(snap, "2026-11-01T12:00:00Z")
        val names = java.util.zip.ZipInputStream(bytes.inputStream()).use { z -> generateSequence { z.nextEntry }.map { it.name }.toList() }
        assertTrue("user/reading/issue-5.json" in names && "manifest.json" in names && "settings.json" in names)
        assertTrue("no tokens or secrets file", names.none { "secret" in it || "token" in it })
    }

    @Test
    fun `a zip that is not an export is refused`() {
        assertThrows(BadExportException::class.java) { PersonalDataCodec.fromZip("hello".toByteArray()) }
        assertThrows(BadExportException::class.java) { PersonalDataCodec.fromZip(zip("readme.txt" to "x")) }
        assertThrows(BadExportException::class.java) { PersonalDataCodec.fromZip(zip("manifest.json" to """{"app":"other"}""")) }
    }

    @Test
    fun `hostile or malformed records are skipped, not trusted`() {
        val bad = zip(
            manifest,
            "user/reading/../evil.json" to """{"read":true,"progress":0.5,"updatedAt":"2026-01-01T00:00:00Z"}""",
            "user/reading/a b.json" to """{"read":true,"progress":0.5,"updatedAt":"2026-01-01T00:00:00Z"}""",
            "user/reading/issue-1.json" to """{"read":"yes","progress":0.5,"updatedAt":"2026-01-01T00:00:00Z"}""",
            "user/reading/issue-2.json" to """{"read":true,"progress":"0.5","updatedAt":"2026-01-01T00:00:00Z"}""",
            "user/reading/issue-3.json" to """{"read":true,"progress":0.5}""",
            "user/reading/issue-6.json" to "not json",
            "user/reading/issue-7.json" to """{"read":true,"progress":7,"anchor":{"block":-4,"offset":1e999},"updatedAt":"2026-01-01T00:00:00Z"}""",
            "elsewhere/issue-8.json" to """{"read":true,"progress":0.5,"updatedAt":"2026-01-01T00:00:00Z"}""",
            "settings.json" to """{"reader.textSize":"22","not.allowed":"x","profile.text":5}""",
        )
        val s = PersonalDataCodec.fromZip(bad)
        assertEquals(listOf("issue-7"), s.readings.map { it.editionId })
        assertEquals("progress clamped", 1f, s.readings.single().progress, 0f)
        assertEquals("a bad anchor is dropped", null, s.readings.single().anchorBlock)
        assertEquals(mapOf("reader.textSize" to "22"), s.settings)
    }

    @Test
    fun `oversized entries are refused`() {
        val huge = zip(manifest, "settings.json" to "x".repeat(1_100_000))
        assertThrows(BadExportException::class.java) { PersonalDataCodec.fromZip(huge) }
    }
}
