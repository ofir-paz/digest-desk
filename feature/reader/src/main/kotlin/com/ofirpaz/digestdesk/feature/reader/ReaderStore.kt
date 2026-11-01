package com.ofirpaz.digestdesk.feature.reader

import com.ofirpaz.digestdesk.core.data.DeskData
import com.ofirpaz.digestdesk.core.model.EditionDetail
import com.ofirpaz.digestdesk.core.model.Neighbours
import com.ofirpaz.digestdesk.core.model.ReadingState
import kotlinx.coroutines.flow.Flow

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

    private companion object {
        const val TEXT_SIZE_PREF = "reader.textSize"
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
