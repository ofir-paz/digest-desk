package com.ofirpaz.digestdesk.core.data.importer

import com.ofirpaz.digestdesk.core.data.EditionRepository
import com.ofirpaz.digestdesk.core.data.ImportOutcome
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/** The result of importing a zip of editions. [failures] are short descriptions that never contain edition text. */
public data class ImportReport(
    public val added: Int,
    public val updated: Int,
    public val unchanged: Int,
    public val failures: List<String>,
) {
    public val imported: Int get() = added + updated
    public val isEmpty: Boolean get() = added + updated + unchanged + failures.size == 0
}

/**
 * Imports editions from a zip file the user picks. It accepts the data-repo layout
 * (`editions/<id>/edition.json` and `edition.html`), a zip of a single `editions` folder, or loose edition
 * folders: any folder holding both files counts as one edition.
 *
 * A zip is untrusted input, so it is only ever read into memory: entry names are used to pair files and
 * are never turned into paths on disk, and the number and size of entries are capped.
 */
public object EditionZipImporter {
    private const val MAX_ENTRY_BYTES = 12L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 200L * 1024 * 1024
    private const val MAX_ENTRIES = 5_000
    private const val JSON = "edition.json"
    private const val HTML = "edition.html"

    public suspend fun import(input: InputStream, repository: EditionRepository): ImportReport {
        val files = mutableMapOf<String, MutableMap<String, ByteArray>>()
        val failures = mutableListOf<String>()
        var entries = 0
        var total = 0L

        try {
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++entries > MAX_ENTRIES) {
                        failures += "The zip has too many files"
                        break
                    }
                    val name = entry.name.replace('\\', '/')
                    val base = name.substringAfterLast('/')
                    if (entry.isDirectory || name.startsWith("__MACOSX/") || (base != JSON && base != HTML)) continue

                    val bytes = readCapped(zip, MAX_ENTRY_BYTES)
                    if (bytes == null) {
                        failures += "${label(name)}: file is too large"
                        continue
                    }
                    total += bytes.size
                    if (total > MAX_TOTAL_BYTES) {
                        failures += "The zip is too large"
                        break
                    }
                    files.getOrPut(name.substringBeforeLast('/', "")) { mutableMapOf() }[base] = bytes
                }
            }
        } catch (_: ZipException) {
            return ImportReport(0, 0, 0, listOf("That file isn't a valid zip"))
        }

        var added = 0
        var updated = 0
        var unchanged = 0
        for ((dir, group) in files.toSortedMap()) {
            val json = group[JSON]
            val html = group[HTML]
            if (json == null || html == null) {
                failures += "${label(dir)}: needs both $JSON and $HTML"
                continue
            }
            when (val outcome = repository.import(json.toString(Charsets.UTF_8), html.toString(Charsets.UTF_8))) {
                is ImportOutcome.Added -> added++
                is ImportOutcome.Updated -> updated++
                is ImportOutcome.Unchanged -> unchanged++
                is ImportOutcome.Failed -> failures += "${label(dir)}: ${outcome.reason}"
            }
        }
        if (files.isEmpty() && failures.isEmpty()) failures += "No editions found in that zip"
        return ImportReport(added, updated, unchanged, failures)
    }

    /** Reads at most [limit] bytes; returns null (and drains nothing further) if the entry is larger. */
    private fun readCapped(zip: ZipInputStream, limit: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var size = 0L
        while (true) {
            val n = zip.read(buffer)
            if (n < 0) break
            size += n
            if (size > limit) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    // Names come from the user's own file but still go into messages, so keep them short and plain.
    private fun label(path: String): String =
        path.substringBeforeLast('/', path).substringAfterLast('/').ifEmpty { "(top level)" }
            .filter { it.isLetterOrDigit() || it in "._- " }.take(40).ifEmpty { "(unnamed)" }
}
