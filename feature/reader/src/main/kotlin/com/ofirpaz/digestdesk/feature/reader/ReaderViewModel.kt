package com.ofirpaz.digestdesk.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ofirpaz.digestdesk.core.model.LibraryEdition
import com.ofirpaz.digestdesk.core.model.LibraryGrouping
import com.ofirpaz.digestdesk.core.model.OutlineItem
import com.ofirpaz.digestdesk.core.reader.ReaderAnchor
import com.ofirpaz.digestdesk.core.reader.ReaderEvent
import com.ofirpaz.digestdesk.core.reader.ReaderNav
import com.ofirpaz.digestdesk.core.reader.ReaderNeighbour
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Tells the page to show an edition. [serial] changes on every request so the same edition can be asked for twice. */
public data class LoadRequest(
    public val id: String,
    public val anchor: ReaderAnchor?,
    public val nav: ReaderNav?,
    public val serial: Int,
)

public data class ReaderUiState(
    public val id: String? = null,
    /** True until the edition's details are read from storage (a moment). */
    public val loading: Boolean = true,
    /** The edition isn't in storage (for example it was deleted). */
    public val missing: Boolean = false,
    public val kicker: String = "",
    public val title: String = "",
    public val outline: List<OutlineItem> = emptyList(),
    public val blockCount: Int = 0,
    public val read: Boolean = false,
    /** How far through the edition, 0.0 to 1.0. Follows the page live. */
    public val progress: Float = 0f,
    public val request: LoadRequest? = null,
    /** Minutes to read the visible layer, from the masthead. */
    public val minutes: Int? = null,
    public val quizId: String? = null,
    /** What "Share" sends: the headline, the dek and the papers with their links. Nothing personal. */
    public val shareText: String = "",
    /** A one-off note for the snackbar. */
    public val message: String? = null,
)

/**
 * Drives the reader screen: loads an edition's details and where the reader stopped, saves the position
 * as it moves (no more than about twice a second), and marks the edition read once passed 93%.
 */
public class ReaderViewModel(private val storage: suspend () -> ReaderStore) : ViewModel() {

    private val _state = MutableStateFlow(ReaderUiState())
    public val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    private val _textSize = MutableStateFlow<Float?>(null)

    /** The reader's chosen text size in sp, or null until it has been read (then the screen's default applies). */
    public val textSize: StateFlow<Float?> = _textSize.asStateFlow()

    private val _helpers = MutableStateFlow(ReadingPrefs())

    /** Reading helper settings. */
    public val helpers: StateFlow<ReadingPrefs> = _helpers.asStateFlow()

    private val _progress = MutableStateFlow(0f)

    /** How far through the edition, live. Separate from [state] so scrolling only redraws what shows it. */
    public val progress: StateFlow<Float> = _progress.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                repo().observeTextSize().collect { _textSize.value = it }
            } catch (_: Exception) {
                // Storage problems are shown by the library screen; the reader just keeps its default size.
            }
        }
        viewModelScope.launch {
            try {
                repo().observeHelpers().collect { _helpers.value = it }
            } catch (_: Exception) {
                // Plain reading.
            }
        }
    }

    public fun setHelpers(prefs: ReadingPrefs) {
        _helpers.value = prefs
        viewModelScope.launch { repo().putHelpers(prefs) }
    }

    public fun setSaved(pid: String, saved: Boolean) {
        val id = _state.value.id ?: return
        viewModelScope.launch {
            repo().setSaved(id, pid, saved)
            _state.update { it.copy(message = if (saved) "Saved to Papers" else "Removed from Papers") }
        }
    }

    public fun answerMcq(quiz: String, question: String, letter: String) {
        val id = _state.value.id ?: return
        viewModelScope.launch { repo().answerMcq(id, quiz, question, letter) }
    }

    public fun saveDraft(quiz: String, question: String, text: String) {
        viewModelScope.launch { repo().saveDraft(quiz, question, text) }
    }

    public fun submit(quiz: String) {
        viewModelScope.launch {
            repo().submit(quiz)
            _state.update { it.copy(message = "Sent. Feedback comes with your next digest run.") }
        }
    }

    private var serial = 0
    private var pending: ReaderEvent.Position? = null
    private var saveJob: Job? = null

    /** The last position the page reported. Used to put the reader back after a web view restart. */
    public var lastAnchor: ReaderAnchor? = null
        private set

    private suspend fun repo(): ReaderStore = storage()

    /** Shows [id]. Switching editions reuses the same page; nothing is reloaded. */
    public fun open(id: String) {
        // Always reload, even for the edition shown last: a fresh screen has a fresh web view that needs telling.
        flush()
        lastAnchor = null
        _state.update { ReaderUiState(id = id, loading = true) }
        viewModelScope.launch {
            val repository = repo()
            val detail = repository.detail(id)
            if (detail == null) {
                _state.update { it.copy(loading = false, missing = true) }
                return@launch
            }
            val reading = repository.readingState(id)
            val near = repository.neighbours(id)
            val anchor = reading?.anchorBlock?.let { ReaderAnchor(it, reading.anchorOffset ?: 0f) }
            lastAnchor = anchor
            _progress.value = reading?.progress ?: 0f
            _state.update {
                ReaderUiState(
                    id = id,
                    loading = false,
                    kicker = "${detail.kind.label.uppercase()} ${detail.meta.n} · ${LibraryGrouping.dayLabel(detail.meta.date)}",
                    title = detail.meta.title,
                    outline = detail.outline,
                    blockCount = detail.blockCount,
                    read = reading?.read ?: false,
                    progress = reading?.progress ?: 0f,
                    request = LoadRequest(id, anchor, ReaderNav(near.older?.toNeighbour(), near.newer?.toNeighbour()), ++serial),
                    minutes = com.ofirpaz.digestdesk.core.model.ReadingTime.parse(detail.meta.rt)?.visibleMinutes,
                    quizId = detail.meta.quiz?.id,
                    shareText = buildString {
                        append(detail.meta.title)
                        if (detail.meta.dek.isNotBlank()) append("\n").append(detail.meta.dek)
                        val links = detail.papers.filter { it.paper.url.isNotBlank() }
                        if (links.isNotEmpty()) {
                            append("\n\nPapers:")
                            links.forEach { append("\n• ").append(it.paper.title).append("\n  ").append(it.paper.url) }
                        }
                    },
                )
            }
        }
    }

    /** The page reports where the reader is. The screen updates at once; storage is written after a short pause. */
    public fun onPosition(p: ReaderEvent.Position) {
        if (p.id != _state.value.id) return
        lastAnchor = ReaderAnchor(p.block, p.offset)
        _progress.value = p.progress
        pending = p
        if (saveJob?.isActive == true) return
        saveJob = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            saveNow()
        }
    }

    /** Writes any pending position right away and queues it for sync. Call when the screen is leaving or the app is pausing. */
    public fun flush() {
        saveJob?.cancel()
        viewModelScope.launch {
            saveNow()
            repo().flushReadingSync()
        }
    }

    private suspend fun saveNow() {
        val p = pending ?: return
        pending = null
        val becameRead = repo().savePosition(p.id, p.block, p.offset, p.progress)
        if (becameRead && _state.value.id == p.id) {
            _state.update { it.copy(read = true, message = "Marked as read") }
        }
    }

    public fun setRead(read: Boolean) {
        val id = _state.value.id ?: return
        _state.update { it.copy(read = read) }
        viewModelScope.launch { repo().setRead(id, read) }
    }

    /** Makes the text one step larger ([direction] 1) or smaller (-1), and remembers it, encrypted. */
    public fun stepTextSize(direction: Int, default: Float) {
        val next = TextSizes.step(_textSize.value ?: default, direction)
        _textSize.value = next
        viewModelScope.launch { repo().putTextSize(next) }
    }

    public fun onMessageShown() {
        _state.update { it.copy(message = null) }
    }

    private fun LibraryEdition.toNeighbour() = ReaderNeighbour(id, label, title)

    private companion object {
        const val SAVE_DELAY_MS = 1_500L
    }
}
