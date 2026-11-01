package com.ofirpaz.digestdesk.feature.reader

import com.ofirpaz.digestdesk.core.data.DeskData
import com.ofirpaz.digestdesk.core.model.EditionDetail
import com.ofirpaz.digestdesk.core.model.Neighbours
import com.ofirpaz.digestdesk.core.model.ReadingState
import com.ofirpaz.digestdesk.core.data.EditionRef
import com.ofirpaz.digestdesk.core.model.QuestionKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Everything the reader screen needs from storage. A fake stands in for it in tests. */
public interface ReaderStore {
    public suspend fun detail(id: String): EditionDetail?
    public suspend fun readingState(id: String): ReadingState?
    public suspend fun neighbours(id: String): Neighbours

    /** Returns true if this save is the one that marked the edition read. */
    public suspend fun savePosition(id: String, block: Int, offset: Float, progress: Float): Boolean
    public suspend fun setRead(id: String, read: Boolean)

    /** Reads and decrypts the edition's page into memory. */
    public suspend fun editionHtml(id: String): String?
    public fun observeTextSize(): Flow<Float?>
    public suspend fun putTextSize(sp: Float)

    /** Saved papers, quiz answers and feedback for one edition, shaped for the page. */
    public fun observeExtras(id: String): Flow<JsonObject?> = flowOf(null)
    public suspend fun setSaved(editionId: String, pid: String, saved: Boolean) {}
    public suspend fun flushReadingSync() {}
    public suspend fun answerMcq(editionId: String, quizId: String, question: String, letter: String) {}
    public suspend fun saveDraft(quizId: String, question: String, text: String) {}
    public suspend fun submit(quizId: String) {}
    public fun observeHelpers(): Flow<ReadingPrefs> = flowOf(ReadingPrefs())
    public suspend fun putHelpers(prefs: ReadingPrefs) {}
}

/** The real thing: the encrypted database, files and preferences. */
public class DeskDataReaderStore(private val data: DeskData) : ReaderStore {
    private val repo get() = data.editions

    override suspend fun detail(id: String): EditionDetail? = repo.detail(id)
    override suspend fun readingState(id: String): ReadingState? = repo.readingState(id)
    override suspend fun neighbours(id: String): Neighbours = repo.neighbours(id)
    override suspend fun savePosition(id: String, block: Int, offset: Float, progress: Float): Boolean =
        repo.savePosition(id, block, offset, progress)
    override suspend fun setRead(id: String, read: Boolean): Unit = repo.setRead(id, read)
    override suspend fun editionHtml(id: String): String? = repo.editionHtml(id)
    override fun observeTextSize(): Flow<Float?> = data.preferences.observeFloat(TEXT_SIZE_PREF)
    override suspend fun putTextSize(sp: Float): Unit = data.preferences.putFloat(TEXT_SIZE_PREF, sp)

    override fun observeExtras(id: String): Flow<JsonObject?> = flow {
        val detail = repo.detail(id) ?: return@flow emit(null)
        val quizId = detail.meta.quiz?.id
        emitAll(
            combine(data.user.observeSaved(), data.user.observeQuizzes(), data.user.observeFeedback()) { saved, quizzes, feedback ->
                val pids = saved.map { it.pid }.toSet()
                buildJsonObject {
                    put("id", id)
                    put("papers", buildJsonArray {
                        detail.papers.forEach { p ->
                            val b = p.blockIndex ?: return@forEach
                            add(buildJsonObject { put("key", p.key); put("block", b); put("saved", p.key in pids) })
                        }
                    })
                    if (quizId != null) {
                        val q = quizzes[quizId]
                        val f = feedback[quizId]
                        put("quiz", buildJsonObject {
                            put("id", quizId)
                            put("type", detail.meta.quiz?.type ?: "mcq")
                            put("answers", JsonObject(q?.answers.orEmpty().mapValues { JsonPrimitive(it.value) }))
                            put("texts", JsonObject(q?.answersText.orEmpty().mapValues { JsonPrimitive(it.value) }))
                            put("done", q?.done == true)
                            if (f != null) put("feedback", buildJsonObject {
                                put("md", f.markdown); put("summary", f.summary)
                                f.score?.let { put("score", it) }; f.total?.let { put("total", it) }
                            })
                        })
                    }
                }
            },
        )
    }

    override suspend fun setSaved(editionId: String, pid: String, saved: Boolean) {
        val detail = repo.detail(editionId) ?: return
        val paper = detail.papers.firstOrNull { it.key == pid } ?: return
        val m = detail.meta
        data.user.setSaved(pid, paper.paper, EditionRef(m.id, detail.kind.wire, m.n, m.date), saved)
    }

    override suspend fun answerMcq(editionId: String, quizId: String, question: String, letter: String) {
        val questions = repo.questions(editionId).filter { it.kind == QuestionKind.Mcq }
        val q = questions.firstOrNull { it.number == question } ?: return
        data.user.answerMcq(quizId, question, letter, letter == q.answer, q.concept, questions.size)
    }

    override suspend fun flushReadingSync(): Unit = repo.flushReadingSync()
    override suspend fun saveDraft(quizId: String, question: String, text: String): Unit = data.user.saveDraft(quizId, question, text)
    override suspend fun submit(quizId: String): Unit = data.user.submit(quizId)

    override fun observeHelpers(): Flow<ReadingPrefs> = data.preferences.observeString(HELPERS_PREF).map { ReadingPrefs.fromJson(it) }
    override suspend fun putHelpers(prefs: ReadingPrefs): Unit = data.preferences.putString(HELPERS_PREF, prefs.toJson().toString())

    private companion object {
        const val TEXT_SIZE_PREF = "reader.textSize"
        const val HELPERS_PREF = "reader.helpers"
    }
}

/** The text sizes the reader steps through, in sp. Body text starts at 18 on the cover screen and 19 inside. */
public object TextSizes {
    public val STEPS: List<Float> = listOf(15f, 16f, 17f, 18f, 19f, 20f, 22f, 24f, 26f, 28f)

    /** The size one step larger ([direction] > 0) or smaller (< 0) than [current], staying within [STEPS]. */
    public fun step(current: Float, direction: Int): Float {
        val nearest = STEPS.indices.minBy { kotlin.math.abs(STEPS[it] - current) }
        return STEPS[(nearest + direction.coerceIn(-1, 1)).coerceIn(0, STEPS.lastIndex)]
    }

    public fun canGrow(current: Float): Boolean = current < STEPS.last()
    public fun canShrink(current: Float): Boolean = current > STEPS.first()

    /** The default for a screen this wide: 19 sp on the inner screen, 18 sp on the cover screen. */
    public fun defaultFor(widthDp: Int): Float = if (widthDp >= 600) 19f else 18f
}
