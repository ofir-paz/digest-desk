package com.ofirpaz.digestdesk

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ofirpaz.digestdesk.core.designsystem.AdaptiveScaffold
import com.ofirpaz.digestdesk.core.designsystem.Breakpoints
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.feature.library.LibraryScreen
import com.ofirpaz.digestdesk.feature.library.LibraryViewModel
import com.ofirpaz.digestdesk.feature.reader.ReaderHint
import com.ofirpaz.digestdesk.feature.reader.ReaderNavigation
import com.ofirpaz.digestdesk.feature.reader.ReaderScreen
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val RailWidth = 72.dp
private val ListWidth = 340.dp

/**
 * The whole app: the library and the reader, laid out for the cover screen (one pane) or the inner screen
 * (rail, list and reader, with a sidebar the reader can hide). See [AdaptiveScaffold].
 */
@Composable
fun AppRoot(app: DigestDeskApp, library: LibraryViewModel, sidebarShortcut: SharedFlow<Unit>) {
    // Which edition is open survives rotation and the process being recreated.
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSelfTest by remember { mutableStateOf(false) }
    var showMyData by remember { mutableStateOf(false) }
    var inspecting by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()   // owned here so the list keeps its place while reading
    val libraryState by library.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val config = LocalConfiguration.current
    val wide = config.screenWidthDp >= Breakpoints.WIDE
    val pushes = config.screenWidthDp >= Breakpoints.PUSH
    val landscape = config.screenWidthDp > config.screenHeightDp

    // The sidebar choice is remembered separately for inner portrait and inner landscape, encrypted on the phone.
    // Until chosen: shown in landscape (there is room), hidden in portrait.
    var portraitChoice by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var landscapeChoice by rememberSaveable { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        try {
            val prefs = app.data.await().preferences
            if (portraitChoice == null) portraitChoice = prefs.observeString("layout.sidebar.portrait").first()?.toBooleanStrictOrNull()
            if (landscapeChoice == null) landscapeChoice = prefs.observeString("layout.sidebar.landscape").first()?.toBooleanStrictOrNull()
        } catch (_: Exception) {
            // Defaults apply.
        }
    }
    val sidebarVisible = if (!wide) openId == null else if (landscape) landscapeChoice ?: true else portraitChoice ?: false
    fun setSidebar(visible: Boolean) {
        if (!wide) return
        val posture = if (landscape) "landscape" else "portrait"
        if (landscape) landscapeChoice = visible else portraitChoice = visible
        scope.launch {
            try {
                app.data.await().preferences.putString("layout.sidebar.$posture", visible.toString())
            } catch (_: Exception) {
                // The choice still applies for this session.
            }
        }
    }
    val toggle by rememberUpdatedState { setSidebar(!sidebarVisible) }
    LaunchedEffect(sidebarShortcut) { sidebarShortcut.collect { toggle() } }

    AdaptiveScaffold(
        wide = wide,
        pushes = pushes,
        sidebarVisible = sidebarVisible,
        sidebarWidth = RailWidth + ListWidth,
        onSidebarChange = ::setSidebar,
        sidebar = {
            Row(Modifier.fillMaxSize()) {
                if (wide) Rail(onYourData = { showMyData = true })
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    LibraryHost(
                        library, listState, selectedId = openId,
                        onOpen = {
                            openId = it
                            if (wide && !pushes) setSidebar(false)   // an overlay gets out of the way once you've chosen
                        },
                        onSelfTest = { showSelfTest = true },
                        onYourData = { showMyData = true },
                    )
                }
            }
        },
    ) {
        // The reader stays here in the tree whatever the layout, so folding and unfolding keeps its web view.
        val id = openId
        if (id != null) {
            ReaderScreen(
                editionId = id,
                store = app::readerStore,
                hint = libraryState.months.flatMap { it.editions }.firstOrNull { it.id == id }
                    ?.let { ReaderHint(it.kicker, it.title, it.progress, it.read) },
                navigation = if (wide) ReaderNavigation.Sidebar(sidebarVisible) { setSidebar(!sidebarVisible) } else ReaderNavigation.Back { openId = null },
                onOpenEdition = { openId = it },
                debuggable = BuildConfig.DEBUG,
                extraMenu = { dismiss ->
                    if (BuildConfig.DEBUG) {
                        DropdownMenuItem(text = { Text("Inspect edition (debug)") }, onClick = { dismiss(); inspecting = id })
                    }
                },
            )
        } else if (wide) {
            EmptyReader(sidebarVisible) { setSidebar(true) }
        }
    }

    inspecting?.let { InspectDialog(app, it) { inspecting = null } }
    if (showMyData) PersonalDataDialog(app) { showMyData = false }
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
private fun Rail(onYourData: () -> Unit) {
    Column(
        Modifier.width(RailWidth).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceVariant)
            .windowInsetsPadding(WindowInsets.systemBars).padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("D", style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 12.dp))
        // Papers, Quizzes and Schedule join this rail in later phases.
        NavigationRailItem(
            selected = true,
            onClick = {},
            icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
            label = { Text("Library") },
        )
        NavigationRailItem(
            selected = false,
            onClick = onYourData,
            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
            label = { Text("Your data") },
        )
    }
}

@Composable
private fun EmptyReader(sidebarVisible: Boolean, onShowSidebar: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Pick an edition to read", style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.onBackground)
        if (!sidebarVisible) {
            TextButton(onClick = onShowSidebar) { Text("Show the library") }
        }
    }
}

@Composable
private fun LibraryHost(
    library: LibraryViewModel,
    listState: LazyListState,
    selectedId: String?,
    onOpen: (String) -> Unit,
    onSelfTest: () -> Unit,
    onYourData: () -> Unit,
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
        selectedId = selectedId,
        extraMenu = { dismiss ->
            DropdownMenuItem(text = { Text("Your data…") }, onClick = { dismiss(); onYourData() })
            if (BuildConfig.DEBUG) {
                DropdownMenuItem(text = { Text("Security self-test (debug)") }, onClick = { dismiss(); onSelfTest() })
            }
        },
    )
}
