package app.digestdesk.core.data

import androidx.room.withTransaction
import app.digestdesk.core.data.db.DeskDatabase
import app.digestdesk.core.data.db.OutboxEntity
import app.digestdesk.core.data.db.RepoFileEntity
import app.digestdesk.core.model.PaperJson
import app.digestdesk.core.model.PaperKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random

// ---- What the screens see ------------------------------------------------------------------------

public data class EditionRef(val id: String, val kind: String, val n: Int, val date: String)

public data class SavedPaper(
    val pid: String,
    val paper: PaperJson,
    val edition: EditionRef?,
    val savedAt: String,
    val zotero: Boolean,
    val zoteroKey: String?,
)

public data class QuizState(
    val quizId: String,
    val type: String,
    val answers: Map<String, String> = emptyMap(),
    val correct: Map<String, Boolean> = emptyMap(),
    val answersText: Map<String, String> = emptyMap(),
    val answered: Int = 0,
    val score: Int? = null,
    val total: Int? = null,
    val done: Boolean = false,
    val wrongConcepts: List<String> = emptyList(),
    val updatedAt: String? = null,
)

public data class QuizFeedback(
    val quizId: String,
    val at: String?,
    val score: Int?,
    val total: Int?,
    val markdown: String,
    val summary: String,
    val wrongConcepts: List<String>,
)

/** How much you care about one subject, 1 (little) to 5 (a lot), in half steps. [detail] lists what it covers. */
public data class Interest(val topic: String, val level: Double, val detail: String = "")

/** What the digest should know about you. Synced as `user/profile.json` so the digest task can read it. */
public data class Profile(
    val about: String = "",
    val research: String = "",
    val knows: String = "",
    val wants: String = "",
    val interests: List<Interest> = emptyList(),
    /** When the digest runs. Null means the digest's own default (Spotlight Monday, Issue Thursday, 07:46). */
    val schedule: DigestSchedule? = null,
    val updatedAt: String? = null,
    /** The digest's name, on every edition. Blank means "ML Paper Digest". */
    val title: String = "",
    /** [FOCUS_PAPERS] (research papers, the default) or [FOCUS_GENERAL] (articles, news, blogs: anything). */
    val focus: String = "",
    /** Sources the reader likes, and ones to avoid. */
    val sources: String = "",
    /** How to write: depth, math, length, tone. */
    val style: String = "",
    /** False when the reader wants editions without a quiz. */
    val quiz: Boolean = true,
) {
    /** True for a digest of research papers (the default); false for articles, news and the like. */
    public val papers: Boolean get() = focus != FOCUS_GENERAL

    public companion object {
        public const val FOCUS_PAPERS: String = "papers"
        public const val FOCUS_GENERAL: String = "general"
        public const val DEFAULT_TITLE: String = "ML Paper Digest"
    }
}

/** One kind of edition on one weekday (ISO, 1 = Monday) at a local time "HH:MM". */
public data class EditionSlot(val weekday: Int, val time: String)

/** The reader's chosen schedule: an Issue and a Spotlight slot (either may be off), in a time zone. */
public data class DigestSchedule(
    val tz: String,
    val issue: EditionSlot?,
    val spotlight: EditionSlot?,
    /** Every weekday (ISO 1-7) with an Issue; [issue] is the first of them, kept for readers of contract v1.2. */
    val issueDays: List<Int> = listOfNotNull(issue?.weekday),
    val spotlightDays: List<Int> = listOfNotNull(spotlight?.weekday),
) {
    /** The one start time all editions share. */
    val time: String get() = issue?.time ?: spotlight?.time ?: DEFAULT_TIME

    public companion object {
        public const val DEFAULT_TIME: String = "08:00"

        /** Any number of days for each kind (none means that kind is off), all at [time]. */
        public fun of(tz: String, issueDays: Collection<Int>, spotlightDays: Collection<Int>, time: String): DigestSchedule {
            val i = issueDays.filter { it in 1..7 }.distinct().sorted()
            val s = spotlightDays.filter { it in 1..7 }.distinct().sorted()
            return DigestSchedule(tz, i.firstOrNull()?.let { EditionSlot(it, time) }, s.firstOrNull()?.let { EditionSlot(it, time) }, i, s)
        }
    }
}

public data class TaskSlot(val weekday: Int, val time: String, val kind: String)

/** The digest's own schedule, from `status/task.json`. [tz] is the zone its times are in; without one, the phone's. */
public data class TaskInfo(
    val slots: List<TaskSlot>,
    val enabled: Boolean,
    val arrivalMinutes: Pair<Int, Int>,
    val tz: String = ZoneId.systemDefault().id,
) {
    public val zone: ZoneId get() = runCatching { ZoneId.of(tz) }.getOrDefault(ZoneId.systemDefault())

    public companion object {
        public val DEFAULT: TaskInfo = TaskInfo(
            listOf(TaskSlot(1, "07:46", "spotlight"), TaskSlot(4, "07:46", "issue")),
            enabled = true,
            arrivalMinutes = 15 to 25,
        )
    }
}

public data class ScheduleControl(
    val skips: Set<String> = emptySet(),
    /** Slot date to local start time, `YYYY-MM-DDTHH:MM`. */
    val delays: Map<String, String> = emptyMap(),
    val pausedUntil: String? = null,
)

public data class RunStatus(val state: String, val edition: String?, val slot: String?, val until: String?, val at: String?, val note: String?)

public data class DigestRequest(
    val id: String,
    val type: String,
    val format: String?,
    val audience: String?,
    val text: String,
    val createdAt: String,
    /** pending, running, done, declined or failed. */
    val status: String,
    val note: String?,
    val resultEdition: String?,
)

/**
 * The app's own files in the data repo (`user/…`) plus what the digest task writes for it to read
 * (`feedback/…`, `status/…`). Every write lands in the encrypted database and in the outbox in one
 * transaction, so the screen updates at once, offline too, and sync pushes it later.
 */
public class UserData internal constructor(
    private val db: DeskDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val repo = db.repo()

    /** Called after every local change. [urgent] is false for reading positions, which can wait a few minutes. */
    public var onLocalChange: (urgent: Boolean) -> Unit = {}

    private fun now(): String = Instant.ofEpochMilli(clock()).toString()

    // ---- Saved papers ----

    public fun observeSaved(): Flow<List<SavedPaper>> = repo.observePrefix("user/saved/").map { rows ->
        rows.mapNotNull { r -> obj(r.content)?.let(::savedFrom) }.sortedByDescending { it.savedAt }
    }

    public suspend fun setSaved(pid: String, paper: PaperJson, edition: EditionRef?, saved: Boolean) {
        val path = "user/saved/${PaperKey.fileKey(pid)}.json"
        if (!saved) return write(path, null)
        val old = read(path)
        write(path, merge(old, mapOf(
            "schema" to 1, "pid" to pid, "title" to paper.title, "authors" to paper.authors, "lab" to paper.lab,
            "url" to paper.url, "arxiv" to paper.arxiv, "slot" to paper.slot, "field" to paper.field,
            "venue" to paper.venue, "role" to paper.role,
            "edition" to edition?.let { JsonObject(mapOf("id" to JsonPrimitive(it.id), "kind" to JsonPrimitive(it.kind), "n" to JsonPrimitive(it.n), "date" to JsonPrimitive(it.date))) },
            "savedAt" to (old?.str("savedAt") ?: now()),
            "zotero" to (old?.bool("zotero") ?: false),
            "zoteroAt" to old?.str("zoteroAt"), "zoteroKey" to old?.str("zoteroKey"),
            "note" to (old?.str("note") ?: ""),
        )))
    }

    public suspend fun markZotero(pid: String, itemKey: String) {
        val path = "user/saved/${PaperKey.fileKey(pid)}.json"
        val old = read(path) ?: return
        write(path, merge(old, mapOf("zotero" to true, "zoteroAt" to now(), "zoteroKey" to itemKey)))
    }

    private fun savedFrom(o: JsonObject): SavedPaper? {
        val pid = o.str("pid") ?: return null
        val e = o["edition"] as? JsonObject
        return SavedPaper(
            pid = pid,
            paper = PaperJson(
                title = o.str("title").orEmpty(), authors = o.str("authors").orEmpty(), lab = o.str("lab").orEmpty(),
                url = o.str("url").orEmpty(), arxiv = o.str("arxiv").orEmpty(), slot = o.str("slot").orEmpty(),
                field = o.str("field").orEmpty(), venue = o.str("venue").orEmpty(), role = o.str("role").orEmpty(),
            ),
            edition = e?.let { EditionRef(it.str("id").orEmpty(), it.str("kind").orEmpty(), it.int("n") ?: 0, it.str("date").orEmpty()) },
            savedAt = o.str("savedAt").orEmpty(),
            zotero = o.bool("zotero") ?: false,
            zoteroKey = o.str("zoteroKey"),
        )
    }

    // ---- Quizzes ----

    public fun observeQuizzes(): Flow<Map<String, QuizState>> = repo.observePrefix("user/quiz/").map { rows ->
        rows.mapNotNull { r -> obj(r.content)?.let(::quizFrom) }.associateBy { it.quizId }
    }

    public fun observeFeedback(): Flow<Map<String, QuizFeedback>> = repo.observePrefix("feedback/").map { rows ->
        rows.mapNotNull { r ->
            val o = obj(r.content) ?: return@mapNotNull null
            val id = o.str("quiz") ?: r.path.removePrefix("feedback/").removeSuffix(".json")
            QuizFeedback(id, o.str("at"), o.int("score"), o.int("total"), o.str("feedback").orEmpty(), o.str("summary").orEmpty(), o.strings("wrongConcepts"))
        }.associateBy { it.quizId }
    }

    /** Records a multiple-choice answer. The first answer to a question counts; tapping again changes nothing. */
    public suspend fun answerMcq(quizId: String, question: String, letter: String, correct: Boolean, concept: String?, total: Int) {
        val path = quizPath(quizId)
        val old = read(path)
        val answers = old.map("answers").toMutableMap()
        if (answers.containsKey(question)) return
        answers[question] = JsonPrimitive(letter)
        val right = old.map("correct").toMutableMap().apply { put(question, JsonPrimitive(correct)) }
        val wrong = (old?.strings("wrongConcepts").orEmpty() + listOfNotNull(concept?.takeIf { !correct && it.isNotBlank() })).distinct()
        val score = right.values.count { it.jsonPrimitive.booleanOrNull == true }
        write(path, merge(old, mapOf(
            "schema" to 1, "quiz" to quizId, "type" to "mcq",
            "answers" to JsonObject(answers), "correct" to JsonObject(right),
            "answered" to answers.size, "score" to score, "total" to total, "done" to (answers.size >= total),
            "wrongConcepts" to JsonArray(wrong.map(::JsonPrimitive)), "updatedAt" to now(),
        )))
    }

    /** Saves a written answer as it is typed. */
    public suspend fun saveDraft(quizId: String, question: String, text: String) {
        val path = quizPath(quizId)
        val old = read(path)
        if (old?.bool("done") == true) return   // submitted answers are final
        val texts = old.map("answersText").toMutableMap().apply { put(question, JsonPrimitive(text.take(20_000))) }
        write(path, merge(old, mapOf(
            "schema" to 1, "quiz" to quizId, "type" to "open", "answersText" to JsonObject(texts),
            "answered" to texts.count { (k, v) -> k != "challenge" && v.jsonPrimitive.contentOrNull?.isNotBlank() == true },
            "done" to false, "updatedAt" to now(), "grading" to (old?.get("grading") ?: JsonNull),
        )))
    }

    /** Sends written answers for feedback: the next digest run grades them. */
    public suspend fun submit(quizId: String) {
        val path = quizPath(quizId)
        val old = read(path) ?: return
        write(path, merge(old, mapOf("done" to true, "submittedAt" to now(), "updatedAt" to now())))
    }

    private fun quizPath(id: String) = "user/quiz/$id.json"

    private fun quizFrom(o: JsonObject): QuizState? {
        val id = o.str("quiz") ?: return null
        return QuizState(
            quizId = id, type = o.str("type") ?: "mcq",
            answers = o.map("answers").mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() },
            correct = o.map("correct").mapValues { it.value.jsonPrimitive.booleanOrNull == true },
            answersText = o.map("answersText").mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() },
            answered = o.int("answered") ?: 0, score = o.int("score"), total = o.int("total"),
            done = o.bool("done") ?: false, wrongConcepts = o.strings("wrongConcepts"), updatedAt = o.str("updatedAt"),
        )
    }

    // ---- Schedule and requests ----

    /**
     * The digest's schedule. Until the digest has written `status/task.json` (a new setup, before its first run),
     * it is the schedule the reader chose in their profile.
     */
    public fun observeTask(): Flow<TaskInfo> = combine(repo.observe("status/task.json"), repo.observe(PROFILE)) { r, profile ->
        val o = obj(r?.content) ?: return@combine obj(profile?.content)?.let(::profileFrom)?.schedule?.let(::taskFromSchedule) ?: TaskInfo.DEFAULT
        val slots = (o["slots"] as? JsonArray)?.mapNotNull { s ->
            val so = s as? JsonObject ?: return@mapNotNull null
            TaskSlot(so.int("weekday") ?: return@mapNotNull null, so.str("time") ?: "07:46", so.str("kind") ?: "issue")
        }?.takeIf { it.isNotEmpty() } ?: TaskInfo.DEFAULT.slots
        val arrival = (o["arrivalMinutes"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.intOrNull }
        TaskInfo(slots, o.bool("enabled") ?: true, if (arrival?.size == 2) arrival[0] to arrival[1] else 15 to 25, o.str("tz") ?: ZoneId.systemDefault().id)
    }

    public fun observeRun(): Flow<RunStatus?> = repo.observe("status/run.json").map { r ->
        obj(r?.content)?.let { RunStatus(it.str("state").orEmpty(), it.str("edition"), it.str("slot"), it.str("until"), it.str("at"), it.str("note")) }
    }

    public fun observeSchedule(): Flow<ScheduleControl> = repo.observe(SCHEDULE).map { r -> scheduleFrom(obj(r?.content)) }

    private fun scheduleFrom(o: JsonObject?): ScheduleControl {
        if (o == null) return ScheduleControl()
        return ScheduleControl(
            skips = o.strings("skips").toSet(),
            delays = o.map("delays").mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() }.filterValues { it.isNotEmpty() },
            pausedUntil = o.str("pausedUntil"),
        )
    }

    public suspend fun updateSchedule(change: (ScheduleControl) -> ScheduleControl) {
        val old = read(SCHEDULE)
        val next = change(scheduleFrom(old))
        // Entries more than a week old are dropped whenever the file is rewritten.
        val cutoff = LocalDate.now().minusDays(7).toString()
        val skips = next.skips.filter { it >= cutoff }.sorted()
        val delays = next.delays.filterKeys { it >= cutoff }.toSortedMap()
        write(SCHEDULE, merge(old, mapOf(
            "schema" to 1,
            "skips" to JsonArray(skips.map(::JsonPrimitive)),
            "delays" to JsonObject(delays.mapValues { JsonPrimitive(it.value) }),
            "pausedUntil" to next.pausedUntil,
            "updatedAt" to now(),
        )))
    }

    public fun observeRequests(): Flow<List<DigestRequest>> =
        kotlinx.coroutines.flow.combine(repo.observePrefix("user/requests/"), repo.observePrefix("status/requests/")) { mine, theirs ->
            val outcomes = theirs.mapNotNull { obj(it.content) }.associateBy { it.str("id").orEmpty() }
            mine.mapNotNull { r ->
                val o = obj(r.content) ?: return@mapNotNull null
                val id = o.str("id") ?: return@mapNotNull null
                val out = outcomes[id]
                val result = out?.get("result") as? JsonObject
                DigestRequest(
                    id = id, type = o.str("type") ?: "next", format = o.str("format"), audience = o.str("audience"),
                    text = o.str("text").orEmpty(), createdAt = o.str("createdAt").orEmpty(),
                    status = out?.str("status") ?: "pending", note = result?.str("note"), resultEdition = result?.str("edition"),
                )
            }.sortedByDescending { it.createdAt }
        }

    /** Creates a request: [type] "now" (with [format] and [audience]) or "next" (a wish for upcoming editions). Returns its id. */
    public suspend fun createRequest(type: String, text: String, format: String? = null, audience: String? = null): String {
        val prefix = if (type == "now") "r" else "n"
        val id = prefix + clock().toString(36) + (1..4).map { "abcdefghijklmnopqrstuvwxyz0123456789"[Random.nextInt(36)] }.joinToString("")
        val fields = buildMap<String, Any?> {
            put("schema", 1); put("id", id); put("type", type)
            if (type == "now") { put("format", format ?: "spotlight"); put("audience", audience ?: "me") }
            put("text", text.trim().take(2_000)); put("createdAt", now()); put("source", "android")
        }
        write("user/requests/$id.json", merge(null, fields))
        return id
    }

    /** Cancels a request the task hasn't picked up yet. */
    public suspend fun cancelRequest(id: String) {
        if (repo.get("status/requests/$id.json") != null) return
        write("user/requests/$id.json", null)
    }

    // ---- Profile and interests ----

    public fun observeProfile(): Flow<Profile?> = repo.observe(PROFILE).map { r -> obj(r?.content)?.let(::profileFrom) }

    public suspend fun saveProfile(p: Profile) {
        val old = read(PROFILE)
        write(PROFILE, merge(old, mapOf(
            "schema" to 1,
            "about" to p.about.take(4_000), "research" to p.research.take(4_000), "knows" to p.knows.take(4_000), "wants" to p.wants.take(4_000),
            "interests" to JsonArray(p.interests.map {
                JsonObject(mapOf(
                    "topic" to JsonPrimitive(it.topic.take(80)),
                    "level" to JsonPrimitive((Math.round(it.level.coerceIn(1.0, 5.0) * 2) / 2.0)),
                    "detail" to JsonPrimitive(it.detail.take(300)),
                ))
            }),
            "schedule" to p.schedule?.let { scheduleJson(it) },
            // Added in contract v1.4; left out while unset, so older profiles read exactly as before.
            "title" to p.title.trim().take(80).ifEmpty { null },
            "focus" to p.focus.takeIf { it == Profile.FOCUS_PAPERS || it == Profile.FOCUS_GENERAL },
            "sources" to p.sources.take(2_000).ifBlank { null },
            "style" to p.style.take(2_000).ifBlank { null },
            "quiz" to p.quiz.takeIf { !it },
            "updatedAt" to now(),
        )).let { o -> JsonObject(o.filter { (k, v) -> v !is JsonNull || k !in OPTIONAL_PROFILE_FIELDS }) })
    }

    // ---- Reading positions (called by EditionRepository) ----

    internal suspend fun writeReading(editionId: String, read: Boolean, readAt: String?, progress: Float, block: Int?, offset: Float?, updatedAt: String) {
        val path = "user/reading/$editionId.json"
        val old = read(path)
        write(path, merge(old, mapOf(
            "schema" to 1, "read" to read, "readAt" to readAt,
            "progress" to (Math.round(progress * 1000) / 1000.0),
            "anchor" to block?.let { JsonObject(mapOf("block" to JsonPrimitive(it), "offset" to JsonPrimitive(Math.round((offset ?: 0f) * 10) / 10.0))) },
            "updatedAt" to updatedAt,
        )), urgent = false)
    }

    // ---- Plumbing ----

    private suspend fun read(path: String): JsonObject? = obj(repo.get(path)?.content)

    private suspend fun write(path: String, content: JsonObject?, urgent: Boolean = true) {
        val text = content?.let { pretty.encodeToString(JsonObject.serializer(), it) + "\n" }
        db.withTransaction {
            if (text == null) repo.delete(path) else repo.upsert(RepoFileEntity(path, sha = null, content = text))
            repo.enqueue(OutboxEntity(path, text, clock()))
        }
        onLocalChange(urgent)
    }

    internal companion object {
        const val SCHEDULE = "user/control/schedule.json"
        const val PROFILE = "user/profile.json"
        val OPTIONAL_PROFILE_FIELDS = setOf("title", "focus", "sources", "style", "quiz")
        @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
        val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

        fun obj(text: String?): JsonObject? = try {
            text?.let { Json.parseToJsonElement(it) as? JsonObject }
        } catch (_: Exception) {
            null
        }

        /** [old] with [fields] laid over it, so fields this app doesn't know survive a rewrite. */
        fun merge(old: JsonObject?, fields: Map<String, Any?>): JsonObject {
            val out = LinkedHashMap<String, JsonElement>(old ?: emptyMap())
            fields.forEach { (k, v) -> out[k] = toJson(v) }
            return JsonObject(out)
        }

        private fun toJson(v: Any?): JsonElement = when (v) {
            null -> JsonNull
            is JsonElement -> v
            is String -> JsonPrimitive(v)
            is Number -> JsonPrimitive(v)
            is Boolean -> JsonPrimitive(v)
            else -> JsonPrimitive(v.toString())
        }

        fun JsonObject.str(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
        fun JsonObject.int(k: String): Int? = (this[k] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
        fun JsonObject.bool(k: String): Boolean? = (this[k] as? JsonPrimitive)?.booleanOrNull
        fun JsonObject.strings(k: String): List<String> = (this[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        fun JsonObject?.map(k: String): Map<String, JsonElement> = (this?.get(k) as? JsonObject).orEmpty()

    }
}

/** Reads a profile from JSON, for example one pasted from Claude. Lenient: text around the JSON is ignored. */
public fun parseProfile(text: String): Profile? {
    val start = text.indexOf('{')
    val end = text.lastIndexOf('}')
    if (start < 0 || end <= start) return null
    return UserData.obj(text.substring(start, end + 1))?.let(::profileFrom)
        ?.takeIf { it.about.isNotBlank() || it.interests.isNotEmpty() || it.research.isNotBlank() }
}

internal fun profileFrom(o: JsonObject): Profile {
    fun str(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
    return Profile(
        about = str("about"), research = str("research"), knows = str("knows"), wants = str("wants"),
        interests = (o["interests"] as? JsonArray)?.mapNotNull { e ->
            val io = e as? JsonObject ?: return@mapNotNull null
            val topic = (io["topic"] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val level = (io["level"] as? JsonPrimitive)?.doubleOrNull ?: 3.0
            Interest(topic.take(80), (Math.round(level.coerceIn(1.0, 5.0) * 2) / 2.0), (io["detail"] as? JsonPrimitive)?.content.orEmpty().take(300))
        }.orEmpty().distinctBy { it.topic.lowercase() },
        schedule = profileScheduleFrom(o["schedule"] as? JsonObject),
        updatedAt = (o["updatedAt"] as? JsonPrimitive)?.content,
        title = str("title").trim().take(80),
        focus = str("focus").trim().lowercase().takeIf { it == Profile.FOCUS_PAPERS || it == Profile.FOCUS_GENERAL }.orEmpty(),
        sources = str("sources"),
        style = str("style"),
        quiz = (o["quiz"] as? JsonPrimitive)?.booleanOrNull ?: true,
    )
}

internal fun scheduleJson(s: DigestSchedule): JsonObject {
    fun slot(e: EditionSlot?) = e?.let { JsonObject(mapOf("weekday" to JsonPrimitive(it.weekday), "time" to JsonPrimitive(it.time))) } ?: JsonNull
    fun days(d: List<Int>) = JsonArray(d.map(::JsonPrimitive))
    return JsonObject(mapOf(
        "tz" to JsonPrimitive(s.tz), "issue" to slot(s.issue), "spotlight" to slot(s.spotlight),
        "issueDays" to days(s.issueDays), "spotlightDays" to days(s.spotlightDays),
    ))
}

internal fun profileScheduleFrom(o: JsonObject?): DigestSchedule? {
    if (o == null) return null
    fun slot(k: String): EditionSlot? {
        val so = o[k] as? JsonObject ?: return null
        val day = (so["weekday"] as? JsonPrimitive)?.intOrNull?.takeIf { it in 1..7 } ?: return null
        val time = (so["time"] as? JsonPrimitive)?.content?.takeIf { Regex("\\d{2}:\\d{2}").matches(it) } ?: "07:46"
        return EditionSlot(day, time)
    }
    val tz = (o["tz"] as? JsonPrimitive)?.content ?: ZoneId.systemDefault().id
    val issue = slot("issue")
    val spotlight = slot("spotlight")
    fun days(k: String, first: EditionSlot?): List<Int> =
        (o[k] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull?.takeIf { d -> d in 1..7 } } ?: listOfNotNull(first?.weekday)
    val time = issue?.time ?: spotlight?.time ?: DigestSchedule.DEFAULT_TIME
    return DigestSchedule.of(tz, days("issueDays", issue), days("spotlightDays", spotlight), time)
}

/** The schedule as it appears in user/profile.json. */
public fun profileScheduleJson(s: DigestSchedule): JsonObject = scheduleJson(s)

/** What a digest set up with [s] will run: an Issue or a Spotlight on each chosen day (an Issue wins a shared day). */
internal fun taskFromSchedule(s: DigestSchedule): TaskInfo {
    val issues = s.issueDays.map { TaskSlot(it, s.time, "issue") }
    val spotlights = s.spotlightDays.filter { it !in s.issueDays }.map { TaskSlot(it, s.time, "spotlight") }
    return TaskInfo((issues + spotlights).sortedBy { it.weekday }, enabled = true, arrivalMinutes = 15 to 25, tz = s.tz)
}
