package com.ofirpaz.digestdesk

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ofirpaz.digestdesk.feature.library.LibraryScreen
import com.ofirpaz.digestdesk.feature.library.LibraryViewModel
import com.ofirpaz.digestdesk.feature.reader.ReaderScreen

/** The library, and the reader on top of it. Phase 1d replaces this with the cover/inner screen layouts. */
@Composable
fun AppRoot(app: DigestDeskApp, library: LibraryViewModel) {
    // Which edition is open survives rotation and the process being recreated.
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSelfTest by remember { mutableStateOf(false) }
    var inspecting by remember { mutableStateOf<String?>(null) }
    // Owned here so the library list keeps its place while an edition is being read.
    val listState = rememberLazyListState()

    val id = openId
    if (id == null) {
        LibraryHost(app, library, listState, onOpen = { openId = it }, onSelfTest = { showSelfTest = true })
    } else {
        ReaderScreen(
            editionId = id,
            store = app::readerStore,
            onBack = { openId = null },
            onOpenEdition = { openId = it },
            debuggable = BuildConfig.DEBUG,
            extraMenu = { dismiss ->
                if (BuildConfig.DEBUG) {
                    DropdownMenuItem(text = { Text("Inspect edition (debug)") }, onClick = { dismiss(); inspecting = id })
                }
            },
        )
    }

    inspecting?.let { InspectDialog(app, it) { inspecting = null } }
    if (showSelfTest) {
        AlertDialog(
            onDismissRequest = { showSelfTest = false },
            confirmButton = { TextButton(onClick = { showSelfTest = false }) { Text("Close") } },
            title = { Text("Security self-test") },
            text = { SelfTestScreen(app) },
        )
    }
}

@Composable
private fun LibraryHost(
    app: DigestDeskApp,
    library: LibraryViewModel,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onOpen: (String) -> Unit,
    onSelfTest: () -> Unit,
) {
    val state by library.state.collectAsStateWithLifecycle()

    // "application/octet-stream" because some file managers don't label zips correctly.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) library.importZip(uri)
    }

    LibraryScreen(
        state = state,
        onQuery = library::onQuery,
        onSearchOpen = library::onSearchOpen,
        onFilter = library::onFilter,
        onOpen = { onOpen(it.id) },
        onToggleRead = { library.toggleRead(it.id, it.read) },
        onImport = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
        onMessageShown = library::onMessageShown,
        listState = listState,
        extraMenu = { dismiss ->
            if (BuildConfig.DEBUG) {
                DropdownMenuItem(text = { Text("Security self-test (debug)") }, onClick = { dismiss(); onSelfTest() })
            }
        },
    )
}
