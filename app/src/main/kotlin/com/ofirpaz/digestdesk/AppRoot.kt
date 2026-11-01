package com.ofirpaz.digestdesk

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ofirpaz.digestdesk.core.model.LibraryEdition
import com.ofirpaz.digestdesk.feature.library.LibraryScreen
import com.ofirpaz.digestdesk.feature.library.LibraryViewModel

/** Phase 1b: the library. Tapping an edition opens the reader once 1c is built. */
@Composable
fun AppRoot(app: DigestDeskApp, library: LibraryViewModel) {
    val state by library.state.collectAsStateWithLifecycle()
    var inspected by remember { mutableStateOf<LibraryEdition?>(null) }
    var showSelfTest by remember { mutableStateOf(false) }

    // "application/octet-stream" because some file managers don't label zips correctly.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) library.importZip(uri)
    }

    LibraryScreen(
        state = state,
        onQuery = library::onQuery,
        onSearchOpen = library::onSearchOpen,
        onFilter = library::onFilter,
        onOpen = { inspected = it },
        onToggleRead = { library.toggleRead(it.id, it.read) },
        onImport = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
        onMessageShown = library::onMessageShown,
        extraMenu = { dismiss ->
            if (BuildConfig.DEBUG) {
                DropdownMenuItem(text = { Text("Security self-test (debug)") }, onClick = { dismiss(); showSelfTest = true })
            }
        },
    )

    inspected?.let { edition ->
        if (BuildConfig.DEBUG) {
            InspectDialog(app, edition) { inspected = null }
        } else {
            AlertDialog(
                onDismissRequest = { inspected = null },
                confirmButton = { TextButton(onClick = { inspected = null }) { Text("OK") } },
                title = { Text(edition.title) },
                text = { Text("The reader arrives in the next update.") },
            )
        }
    }

    if (showSelfTest) {
        AlertDialog(
            onDismissRequest = { showSelfTest = false },
            confirmButton = { TextButton(onClick = { showSelfTest = false }) { Text("Close") } },
            title = { Text("Security self-test") },
            text = { SelfTestScreen(app) },
        )
    }
}
