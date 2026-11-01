package com.ofirpaz.digestdesk.feature.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ofirpaz.digestdesk.core.data.DeskData
import com.ofirpaz.digestdesk.core.data.EditionRepository
import com.ofirpaz.digestdesk.core.data.importer.EditionZipImporter
import com.ofirpaz.digestdesk.core.data.importer.ImportReport
import com.ofirpaz.digestdesk.core.model.LibraryFilter
import com.ofirpaz.digestdesk.core.model.LibraryGrouping
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream

/**
 * Drives the library screen. [data] opens the encrypted storage (slow on first run, so the screen shows
 * a skeleton meanwhile) and [openStream] reads a file the user picked.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
public class LibraryViewModel(
    private val data: suspend () -> DeskData,
    private val openStream: (Uri) -> InputStream?,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(LibraryFilter.All)
    private val searchOpen = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)
    private val importing = MutableStateFlow(false)
    private var repository: EditionRepository? = null

    private data class Controls(val query: String, val filter: LibraryFilter, val searchOpen: Boolean)

    public val state: StateFlow<LibraryUiState> = flow {
        val storage = runCatching { data() }.getOrNull()
        if (storage == null) {
            emit(LibraryUiState(loading = false, storageError = true))
            return@flow
        }
        val repo = storage.editions.also { repository = it }

        val controls = combine(query, filter, searchOpen, ::Controls)
        val listing = combine(query.debounce(SEARCH_DELAY_MS), filter) { q, f -> q to f }
            .flatMapLatest { (q, f) -> combine(repo.library(f, q), repo.count()) { list, total -> list to total } }

        emitAll(
            combine(listing, controls, message, importing) { (list, total), c, msg, busy ->
                LibraryUiState(
                    loading = false,
                    query = c.query,
                    searchOpen = c.searchOpen,
                    filter = c.filter,
                    months = LibraryGrouping.byMonth(list),
                    totalEditions = total,
                    message = msg,
                    importing = busy,
                )
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), LibraryUiState())

    public fun onQuery(text: String) {
        query.value = text.take(MAX_QUERY_CHARS)
    }

    public fun onFilter(value: LibraryFilter) {
        filter.value = value
    }

    public fun onSearchOpen(open: Boolean) {
        searchOpen.value = open
        if (!open) query.value = ""
    }

    public fun onMessageShown() {
        message.value = null
    }

    public fun toggleRead(id: String, currentlyRead: Boolean) {
        val repo = repository ?: return
        viewModelScope.launch { repo.setRead(id, !currentlyRead) }
    }

    /** Imports the zip the user picked. Progress and the result show up in [state]. */
    public fun importZip(uri: Uri) {
        val repo = repository ?: return
        viewModelScope.launch {
            importing.value = true
            message.value = try {
                val stream = openStream(uri)
                if (stream == null) {
                    "Couldn't open that file"
                } else {
                    withContext(Dispatchers.IO) { stream.use { EditionZipImporter.import(it, repo) } }.summary()
                }
            } catch (e: Exception) {
                // Only the type: messages can echo file contents or paths.
                "Import failed (${e::class.simpleName})"
            } finally {
                importing.value = false
            }
        }
    }

    private companion object {
        const val SEARCH_DELAY_MS = 120L
        const val STOP_TIMEOUT_MS = 5_000L
        const val MAX_QUERY_CHARS = 200
    }
}

/** A short, plain sentence for the snackbar after an import. */
public fun ImportReport.summary(): String {
    val parts = buildList {
        if (added > 0) add(if (added == 1) "Added 1 edition" else "Added $added editions")
        if (updated > 0) add(if (updated == 1) "updated 1" else "updated $updated")
        if (unchanged > 0) add("$unchanged already up to date")
    }
    val ok = parts.joinToString(", ").replaceFirstChar { it.uppercase() }
    return when {
        failures.isEmpty() -> ok.ifEmpty { "Nothing to import" }
        ok.isEmpty() -> failures.first() + if (failures.size > 1) " (and ${failures.size - 1} more)" else ""
        else -> "$ok. ${failures.size} couldn't be imported: ${failures.first()}"
    }
}
