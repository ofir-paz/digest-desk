package com.ofirpaz.digestdesk.core.data

import androidx.room.withTransaction
import com.ofirpaz.digestdesk.core.data.db.DeskDatabase
import com.ofirpaz.digestdesk.core.data.db.EditionEntity
import com.ofirpaz.digestdesk.core.data.db.EditionFts
import com.ofirpaz.digestdesk.core.data.db.LibraryRow
import com.ofirpaz.digestdesk.core.data.db.OutlineEntity
import com.ofirpaz.digestdesk.core.data.db.PaperEntity
import com.ofirpaz.digestdesk.core.data.db.QuestionEntity
import com.ofirpaz.digestdesk.core.data.db.ReadingEntity
import com.ofirpaz.digestdesk.core.data.files.EditionFileStore
import com.ofirpaz.digestdesk.core.data.importer.EditionParser
import com.ofirpaz.digestdesk.core.model.ContractJson
import com.ofirpaz.digestdesk.core.model.EditionDetail
import com.ofirpaz.digestdesk.core.model.EditionKind
import com.ofirpaz.digestdesk.core.model.LibraryEdition
import com.ofirpaz.digestdesk.core.model.LibraryFilter
import com.ofirpaz.digestdesk.core.model.McqOption
import com.ofirpaz.digestdesk.core.model.OutlineItem
import com.ofirpaz.digestdesk.core.model.OutlineKind
import com.ofirpaz.digestdesk.core.model.PaperJson
import com.ofirpaz.digestdesk.core.model.PaperMatch
import com.ofirpaz.digestdesk.core.model.ParseResult
import com.ofirpaz.digestdesk.core.model.ParsedEdition
import com.ofirpaz.digestdesk.core.model.ParsedPaper
import com.ofirpaz.digestdesk.core.model.Neighbours
import com.ofirpaz.digestdesk.core.model.ParsedQuestion
import com.ofirpaz.digestdesk.core.model.QuestionKind
import com.ofirpaz.digestdesk.core.model.ReadingRecord
import com.ofirpaz.digestdesk.core.model.ReadingState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.time.Instant

/** How an import of reading state would change things: new records, records replaced because they are newer, and records kept because yours are newer or equal. */
/** A paper as it appears in one edition. */
public data class PaperInEdition(val paper: ParsedPaper, val edition: EditionRef, val editionTitle: String)

public data class QuizEdition(val edition: EditionRef, val title: String, val quizId: String, val type: String, val count: Int)

public data class MergeCounts(public val added: Int, public val replaced: Int, public val kept: Int)

/** What happened when one edition was imported. */
public sealed interface ImportOutcome {
    public data class Added(public val id: String, public val warnings: List<String>) : ImportOutcome
    public data class Updated(public val id: String, public val warnings: List<String>) : ImportOutcome
    public data class Unchanged(public val id: String) : ImportOutcome

    /** Nothing was changed; a previous copy of the edition, if any, is still there. [reason] never contains edition text. */
    public data class Failed(public val reason: String) : ImportOutcome
}

/**
 * Everything the UI knows about editions. It reads only from the local database and files; it never
 * touches the network. Sync (Phase 2) and folder import feed it through [import].
 */
public class EditionRepository internal constructor(
    private val db: DeskDatabase,
    private val files: EditionFileStore,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val editions = db.editions()
    private val reading = db.reading()

    /** Where reading changes are queued for sync. Set by [DeskData]. */
    internal var userData: UserData? = null

    private suspend fun store(r: ReadingEntity) {
        reading.upsert(r)
        queueReadingSync(r)
    }

    private suspend fun queueReadingSync(r: ReadingEntity) {
        userData?.writeReading(r.editionId, r.read, r.readAt, r.progress, r.anchorBlock, r.anchorOffset, r.updatedAt)
    }

    // Positions saved while scrolling are only queued for sync when reading stops (see [flushReadingSync]),
    // so scrolling never touches more than the one small reading row.
    private val unsynced = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** Queues the latest position of every edition read since the last call, for sync. Call when the reader pauses or leaves. */
    public suspend fun flushReadingSync() {
        val ids = unsynced.toList()
        unsynced.removeAll(ids.toSet())
        ids.forEach { id -> reading.get(id)?.let { queueReadingSync(it) } }
    }

    /** Applies a reading record from the data repo if it is newer than ours. Not queued for push: it came from there. */
    internal suspend fun applyRemoteReading(r: ReadingRecord) {
        val mine = reading.get(r.editionId)
        if (mine == null || instantOf(r.updatedAt) > instantOf(mine.updatedAt)) reading.upsert(r.toEntity())
    }

    /** Every paper of every edition, newest edition first. */
    public fun allPapers(): Flow<List<PaperInEdition>> = editions.observeAllPapers().map { rows ->
        rows.map { PaperInEdition(it.paper.toDomain(), EditionRef(it.paper.editionId, it.editionKind, it.editionN, it.editionDate), it.editionTitle) }
    }

    /** Every edition that has a quiz, newest first. */
    public fun quizEditions(): Flow<List<QuizEdition>> = editions.observeQuizEditions().map { rows ->
        rows.map { QuizEdition(EditionRef(it.id, it.kind, it.n, it.date), it.title, it.quizId, it.quizType, it.quizCount) }
    }

    public suspend fun questions(editionId: String): List<ParsedQuestion> = editions.questions(editionId).map { it.toDomain() }

    /** The library, newest first, narrowed by [filter] and by [query] (matched against all text). */
    public fun library(filter: LibraryFilter = LibraryFilter.All, query: String = ""): Flow<List<LibraryEdition>> {
        val match = SearchQuery.toMatch(query)
        val hits: Flow<Set<String>?> = if (match == null) flowOf(null) else editions.observeSearchHits(match).map { it.toSet() }
        return combine(editions.observeLibrary(), hits) { rows, found ->
            rows.asSequence()
                .filter { found == null || it.id in found }
                .mapNotNull { it.toDomain() }
                .filter { filter.accepts(it) }
                .toList()
        }
    }

    public fun count(): Flow<Int> = editions.observeCount()

    /** Reads, validates and stores one edition. Never throws for bad input; see [ImportOutcome.Failed]. */
    public suspend fun import(editionJson: String, editionHtml: String): ImportOutcome {
        val parsed = when (val r = EditionParser.parse(editionJson, editionHtml)) {
            is ParseResult.Failure -> return ImportOutcome.Failed(r.reason)
            is ParseResult.Success -> r.edition
        }
        val id = parsed.meta.id
        val hash = sha256(editionJson + "\u0000" + editionHtml)
        val existing = editions.contentHash(id)
        if (existing == hash) return ImportOutcome.Unchanged(id)

        try {
            files.stage(id, editionHtml)
            db.withTransaction {
                editions.deletePapers(id)
                editions.deleteQuestions(id)
                editions.deleteOutline(id)
                editions.deleteSearch(id)
                editions.upsert(parsed.toEntity(editionJson, hash, clock()))
                editions.insertPapers(parsed.papers.map { it.toEntity(id) })
                editions.insertQuestions(parsed.questions.map { it.toEntity(id) })
                editions.insertOutline(parsed.outline.mapIndexed { i, o -> OutlineEntity(id, i, o.title, o.kind.name, o.blockIndex) })
                editions.insertSearch(parsed.toSearchRow())
            }
            files.commit(id)
        } catch (e: Exception) {
            files.discard(id)
            // Only the exception type is reported: messages can echo data.
            return ImportOutcome.Failed("Could not save the edition (${e::class.simpleName})")
        }
        return if (existing == null) ImportOutcome.Added(id, parsed.warnings) else ImportOutcome.Updated(id, parsed.warnings)
    }

    /** The edition's original HTML, decrypted into memory. Null if the edition isn't stored. */
    public suspend fun editionHtml(id: String): String? = files.read(id)

    public suspend fun detail(id: String): EditionDetail? {
        val e = editions.get(id) ?: return null
        val kind = EditionKind.fromWire(e.kind) ?: return null
        return EditionDetail(
            meta = ContractJson.parseEdition(e.rawJson),
            kind = kind,
            papers = editions.papers(id).map { it.toDomain() },
            outline = editions.outline(id).map { OutlineItem(it.title, outlineKind(it.kind), it.blockIndex) },
            blockCount = e.blockCount,
            questions = editions.questions(id).map { it.toDomain() },
        )
    }

    /** Marks an edition read or unread by hand. Where the reader stopped is kept either way. */
    public suspend fun setRead(id: String, read: Boolean) {
        val now = Instant.ofEpochMilli(clock()).toString()
        val old = reading.get(id)
        store(
            ReadingEntity(
                editionId = id,
                read = read,
                readAt = if (read) (old?.readAt ?: now) else null,
                progress = old?.progress ?: 0f,
                anchorBlock = old?.anchorBlock,
                anchorOffset = old?.anchorOffset,
                updatedAt = now,
            ),
        )
    }

    public suspend fun readingState(id: String): ReadingState? =
        reading.get(id)?.let { ReadingState(it.read, it.progress, it.anchorBlock, it.anchorOffset) }

    /**
     * Remembers where the reader is. Crossing [ReadingState.READ_THRESHOLD] marks the edition read; reading on
     * from there, or going back and forward again, never un-reads it, and only a fresh crossing re-reads one
     * that was marked unread by hand. Returns true if this call is the one that marked it read.
     */
    public suspend fun savePosition(id: String, block: Int, offset: Float, progress: Float): Boolean {
        val now = Instant.ofEpochMilli(clock()).toString()
        val old = reading.get(id)
        val p = progress.coerceIn(0f, 1f)
        val crossed = p >= ReadingState.READ_THRESHOLD && (old == null || old.progress < ReadingState.READ_THRESHOLD)
        val nowRead = (old?.read ?: false) || crossed
        unsynced += id
        reading.upsert(
            ReadingEntity(
                editionId = id,
                read = nowRead,
                readAt = if (nowRead) (old?.readAt ?: now) else null,
                progress = p,
                anchorBlock = block.coerceAtLeast(0),
                anchorOffset = offset,
                updatedAt = now,
            ),
        )
        return crossed && old?.read != true
    }

    /** Every reading record, for export. */
    public suspend fun readingRecords(): List<ReadingRecord> = reading.all().map {
        ReadingRecord(it.editionId, it.read, it.readAt, it.progress, it.anchorBlock, it.anchorOffset, it.updatedAt)
    }

    /** What importing [records] would do, without doing it. */
    public suspend fun previewReading(records: List<ReadingRecord>): MergeCounts = merge(records, apply = false)

    /** Merges imported reading state. For each edition the record with the newer [ReadingRecord.updatedAt] wins. */
    public suspend fun mergeReading(records: List<ReadingRecord>): MergeCounts = merge(records, apply = true)

    private suspend fun merge(records: List<ReadingRecord>, apply: Boolean): MergeCounts {
        var added = 0; var replaced = 0; var kept = 0
        for (r in records) {
            val mine = reading.get(r.editionId)
            when {
                mine == null -> { added++; if (apply) reading.upsert(r.toEntity()) }
                instantOf(r.updatedAt) > instantOf(mine.updatedAt) -> { replaced++; if (apply) reading.upsert(r.toEntity()) }
                else -> kept++
            }
        }
        return MergeCounts(added, replaced, kept)
    }

    private fun instantOf(text: String): Instant = try { Instant.parse(text) } catch (_: Exception) { Instant.EPOCH }

    private fun ReadingRecord.toEntity() = ReadingEntity(editionId, read, readAt, progress.coerceIn(0f, 1f), anchorBlock, anchorOffset, updatedAt)

    /** The editions just older and just newer than [id] in the library's order. */
    public suspend fun neighbours(id: String): Neighbours {
        val all = editions.libraryRows().mapNotNull { it.toDomain() }
        val i = all.indexOfFirst { it.id == id }
        if (i < 0) return Neighbours(null, null)
        return Neighbours(older = all.getOrNull(i + 1), newer = all.getOrNull(i - 1))
    }

    public suspend fun delete(id: String) {
        db.withTransaction {
            editions.deleteSearch(id)
            editions.delete(id)
        }
        files.delete(id)
    }

    /** Removes every edition and all reading state. Used by "Delete all local data". */
    public suspend fun deleteEverything() {
        db.withTransaction {
            editions.deleteAllSearch()
            editions.deleteAll()
            reading.deleteAll()
        }
        files.deleteAll()
    }

    // ---- Mapping ------------------------------------------------------------------------------

    private fun LibraryFilter.accepts(e: LibraryEdition): Boolean = when (this) {
        LibraryFilter.All -> true
        LibraryFilter.Unread -> !e.read
        LibraryFilter.Issues -> e.kind == EditionKind.Issue
        LibraryFilter.Spotlights -> e.kind == EditionKind.Spotlight
        LibraryFilter.QuizToDo -> e.quizType != null   // the screen then hides quizzes already done
    }

    private fun LibraryRow.toDomain(): LibraryEdition? {
        val k = EditionKind.fromWire(kind) ?: return null
        return LibraryEdition(
            id = id, kind = k, number = n, date = date, title = title, dek = dek,
            visibleMinutes = visibleMinutes, fullMinutes = fullMinutes,
            read = read, progress = progress.coerceIn(0f, 1f), quizType = quizType, audience = audience,
        )
    }

    private fun ParsedEdition.toEntity(rawJson: String, hash: String, now: Long) = EditionEntity(
        id = meta.id, kind = kind.wire, n = meta.n, date = meta.date, title = meta.title, dek = meta.dek,
        rtText = meta.rt, visibleMinutes = readingTime?.visibleMinutes, fullMinutes = readingTime?.fullMinutes,
        audience = meta.audience, request = meta.request, createdAt = meta.createdAt,
        quizId = meta.quiz?.id, quizType = meta.quiz?.type, quizCount = meta.quiz?.count ?: 0,
        blockCount = blockCount, contentHash = hash, rawJson = rawJson, importedAt = now,
        warnings = warnings.joinToString("\n"),
    )

    private fun ParsedEdition.toSearchRow() = EditionFts(
        editionId = meta.id,
        title = meta.title,
        dek = meta.dek,
        papers = papers.joinToString(" ") { "${it.paper.title} ${it.paper.authors} ${it.paper.lab}" },
        body = bodyText,
    )

    private fun ParsedPaper.toEntity(editionId: String) = PaperEntity(
        editionId = editionId, key = key, title = paper.title, authors = paper.authors, lab = paper.lab,
        url = paper.url, arxiv = paper.arxiv, slot = paper.slot, field = paper.field, venue = paper.venue,
        role = paper.role, match = match.name, sectionIndex = sectionIndex, blockIndex = blockIndex,
    )

    private fun PaperEntity.toDomain() = ParsedPaper(
        key = key,
        paper = PaperJson(title, authors, lab, url, arxiv, slot, field, venue, role),
        match = PaperMatch.entries.firstOrNull { it.name == match } ?: PaperMatch.SectionOnly,
        sectionIndex = sectionIndex,
        blockIndex = blockIndex,
    )

    private fun ParsedQuestion.toEntity(editionId: String) = QuestionEntity(
        editionId = editionId, quizId = quizId, number = number, kind = kind.name,
        stemHtml = stemHtml, stemText = stemText,
        optionsJson = if (options.isEmpty()) "" else optionsToJson(options),
        answer = answer, concept = concept, whyHtml = whyHtml,
    )

    private fun QuestionEntity.toDomain() = ParsedQuestion(
        quizId = quizId, number = number,
        kind = QuestionKind.entries.firstOrNull { it.name == kind } ?: QuestionKind.Open,
        stemHtml = stemHtml, stemText = stemText,
        options = if (optionsJson.isEmpty()) emptyList() else optionsFromJson(optionsJson),
        answer = answer, concept = concept, whyHtml = whyHtml,
    )

    private fun outlineKind(name: String) = OutlineKind.entries.firstOrNull { it.name == name } ?: OutlineKind.Other

    private fun optionsToJson(options: List<McqOption>): String =
        Json.encodeToString(ListSerializer(ListSerializer(String.serializer())), options.map { listOf(it.letter, it.html, it.text) })

    private fun optionsFromJson(text: String): List<McqOption> =
        Json.decodeFromString(ListSerializer(ListSerializer(String.serializer())), text).map { McqOption(it[0], it[1], it[2]) }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
