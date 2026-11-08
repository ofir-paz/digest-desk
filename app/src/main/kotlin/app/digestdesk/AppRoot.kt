package app.digestdesk

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.digestdesk.core.data.sync.SyncException
import app.digestdesk.core.designsystem.AdaptiveScaffold
import app.digestdesk.core.designsystem.Breakpoints
import app.digestdesk.core.designsystem.DeskIcons
import app.digestdesk.core.designsystem.DeskTheme
import app.digestdesk.feature.library.LibraryScreen
import app.digestdesk.feature.library.LibraryStatus
import app.digestdesk.feature.library.LibraryViewModel
import app.digestdesk.feature.reader.ReaderHint
import app.digestdesk.feature.reader.ReaderNavigation
import app.digestdesk.feature.reader.ReaderScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val RailWidth = 80.dp
private val ListWidth = 360.dp

enum class Dest(val label: String, val icon: ImageVector) {
    Library("Library", DeskIcons.Library),
    Papers("Papers", DeskIcons.Bookmark),
    Quizzes("Quizzes", DeskIcons.Quiz),
    Schedule("Schedule", DeskIcons.Schedule),
    Settings("Settings", Icons.Default.Settings),
}

/** The tab's name; the saved-items tab is "Papers" for a research digest and "Saved" for any other. */
@Composable
fun Dest.title(): String = if (this == Dest.Papers) LocalNouns.current.tab else label

/** Asks the reader to jump somewhere once the edition is shown: a block, or the quiz. */
const val JUMP_TO_QUIZ = -1

/**
 * The whole app. Cover screen: one screen at a time with a bottom bar, and the reader full screen.
 * Inner screen: a rail, the list pane (the "sidebar") and the reader, with a sidebar the reader can hide.
 */
@Composable
fun AppRoot(app: DigestDeskApp, library: LibraryViewModel, desk: DeskViewModel, sidebarShortcut: SharedFlow<Unit>, openRequests: SharedFlow<String>) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var jump by rememberSaveable { mutableStateOf<Int?>(null) }
    var dest by rememberSaveable { mutableStateOf(Dest.Library) }
    var showSelfTest by remember { mutableStateOf(false) }
    var showMyData by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf(false) }
    var setupOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (needsSetup(app)) setupOpen = true }
    var inspecting by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()   // owned here so the list keeps its place while reading
    val libraryState by library.state.collectAsStateWithLifecycle()
    val settings by desk.settings.collectAsStateWithLifecycle()
    val theme by app.theme.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val message by desk.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); desk.onMessageShown() } }

    val config = LocalConfiguration.current
    val wide = config.screenWidthDp >= Breakpoints.WIDE
    val pushes = config.screenWidthDp >= Breakpoints.PUSH
    val landscape = config.screenWidthDp > config.screenHeightDp

    // The sidebar choice is remembered separately for inner portrait and inner landscape, encrypted on the phone.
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
    val sidebarVisible = when {
        !wide -> openId == null
        openId == null -> true
        landscape -> landscapeChoice ?: true
        else -> portraitChoice ?: false
    }
    fun setSidebar(visible: Boolean) {
        if (!wide) return
        val posture = if (landscape) "landscape" else "portrait"
        if (landscape) landscapeChoice = visible else portraitChoice = visible
        scope.launch {
            try { app.data.await().preferences.putString("layout.sidebar.$posture", visible.toString()) } catch (_: Exception) { }
        }
    }
    val toggle by rememberUpdatedState { setSidebar(!sidebarVisible) }
    LaunchedEffect(sidebarShortcut) { sidebarShortcut.collect { toggle() } }

    fun open(id: String, at: Int? = null) {
        openId = id
        jump = at
        if (wide && !pushes) setSidebar(false)   // an overlay gets out of the way once you've chosen
    }
    LaunchedEffect(openRequests) { openRequests.collect { open(it) } }

    // Ticks once a minute so "Updated 5 min ago" stays true.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = System.currentTimeMillis() } }
    val refreshing by desk.refreshing.collectAsStateWithLifecycle()
    val sync = settings.sync
    val status = when {
        sync == null -> null
        !sync.connected -> LibraryStatus("Not connected · Connect", onClick = { connecting = true })
        refreshing || sync.running -> LibraryStatus("Syncing…", refreshing = refreshing, syncing = true)
        sync.errorKind == SyncException.Kind.Network -> LibraryStatus("Offline · showing saved copies", onClick = desk::syncNow)
        sync.errorKind == SyncException.Kind.Auth -> LibraryStatus("GitHub rejected the token · Replace it", problem = true, onClick = { connecting = true })
        sync.lastError != null -> LibraryStatus("Sync failed · Retry", problem = true, onClick = desk::syncNow)
        else -> LibraryStatus("Updated ${ago(sync.lastSuccess, now)}")
    }

    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) library.importZip(uri) }

    @Composable
    fun Pane(modifier: Modifier) {
        when (dest) {
            Dest.Library -> {
                val quizLabels by desk.quizLabels.collectAsStateWithLifecycle()
                val topics by desk.topics.collectAsStateWithLifecycle()
                val onTopic: (String) -> Unit = { t -> library.onSearchOpen(true); library.onQuery(t) }
                // With nothing open on the inner screen the library has the whole width; topics fill the extra room.
                val fullWidth = wide && openId == null
                val sideTopics = fullWidth && config.screenWidthDp - RailWidth.value >= 1000
                Row(modifier) {
                LibraryScreen(
                    state = libraryState,
                    onQuery = library::onQuery,
                    onSearchOpen = library::onSearchOpen,
                    onFilter = library::onFilter,
                    onOpen = { open(it.id) },
                    onToggleRead = { library.toggleRead(it.id, it.read) },
                    onImport = { pickZip.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
                    onMessageShown = library::onMessageShown,
                    modifier = Modifier.weight(1f),
                    listState = listState,
                    selectedId = openId,
                    status = status,
                    onRefresh = if (sync?.connected == true) desk::syncNow else null,
                    quizLabels = quizLabels,
                    onConnect = if (sync?.connected == false) ({ connecting = true }) else null,
                    subjects = desk.subjects.collectAsStateWithLifecycle().value,
                    topContent = if (fullWidth && !sideTopics && topics.words.isNotEmpty() && !libraryState.searchOpen) ({ TopicCloud(topics, compact = true, onTopic = onTopic) }) else null,
                    extraMenu = { dismiss ->
                        if (BuildConfig.DEBUG) DropdownMenuItem(text = { Text("Security self-test (debug)") }, onClick = { dismiss(); showSelfTest = true })
                    },
                    kicker = LocalNouns.current.digest.uppercase(),
                )
                if (sideTopics && topics.words.isNotEmpty()) {
                    Box(Modifier.width(360.dp).fillMaxHeight().statusBarsPadding().padding(top = 24.dp, end = 24.dp)) {
                        TopicCloud(topics, compact = false, onTopic = onTopic)
                    }
                }
                }
            }
            Dest.Papers -> PapersScreen(desk, onOpenSection = { id, block -> open(id, block) }, modifier = modifier.statusBarsPadding())
            Dest.Quizzes -> QuizzesScreen(desk, onOpenQuiz = { open(it, JUMP_TO_QUIZ) }, modifier = modifier.statusBarsPadding())
            Dest.Schedule -> ScheduleScreen(desk, onOpenEdition = { open(it) }, modifier = modifier.statusBarsPadding())
            Dest.Settings -> SettingsScreen(desk, app, onConnect = { connecting = true }, onYourData = { showMyData = true }, onSetup = { setupOpen = true }, modifier = modifier.statusBarsPadding())
        }
    }

    // On the cover screen, back from another tab goes to the library first.
    BackHandler(enabled = !wide && openId == null && dest != Dest.Library) { dest = Dest.Library }
    // Inner screen: back closes the open edition first, then returns to the library, and only then leaves the app.
    BackHandler(enabled = wide && openId != null) { openId = null }
    BackHandler(enabled = wide && openId == null && dest != Dest.Library) { dest = Dest.Library }

    Box(Modifier.fillMaxSize()) {
        if (wide && openId == null) {
            // Nothing to read: the rail and the chosen screen take the whole display.
            Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                Rail(dest) { dest = it }
                // Ends above the taskbar on the inner screen, so nothing hides behind its icons.
                Pane(Modifier.weight(1f).fillMaxHeight().navigationBarsPadding())
            }
        } else AdaptiveScaffold(
            wide = wide,
            pushes = pushes,
            sidebarVisible = sidebarVisible,
            sidebarWidth = RailWidth + ListWidth,
            onSidebarChange = ::setSidebar,
            sidebar = {
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        Rail(dest) { dest = it }
                        Pane(Modifier.weight(1f).fillMaxHeight().navigationBarsPadding())
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Pane(Modifier.weight(1f))
                        NavigationBar {
                            Dest.entries.forEach { d ->
                                NavigationBarItem(selected = d == dest, onClick = { dest = d }, icon = { Icon(d.icon, contentDescription = null) }, label = { NavLabel(d.title()) })
                            }
                        }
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
                    // Taken once per edition: the library changes as you read, and the reader needn't hear about it.
                    hint = remember(id) {
                        libraryState.months.flatMap { it.editions }.firstOrNull { it.id == id }?.let { ReaderHint(it.kicker, it.title, it.progress, it.read) }
                    },
                    navigation = if (wide) ReaderNavigation.Sidebar(sidebarVisible, onToggle = { setSidebar(!sidebarVisible) }, onClose = { openId = null })
                    else ReaderNavigation.Back { openId = null },
                    onOpenEdition = { open(it) },
                    theme = theme,
                    onTheme = desk::setTheme,
                    jumpToBlock = jump,
                    onJumpDone = { jump = null },
                    debuggable = BuildConfig.DEBUG,
                    extraMenu = { dismiss ->
                        if (BuildConfig.DEBUG) DropdownMenuItem(text = { Text("Inspect edition (debug)") }, onClick = { dismiss(); inspecting = id })
                    },
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (wide) 24.dp else 96.dp))
    }

    if (setupOpen) SetupFlow(app, desk, onFinish = { setupOpen = false })
    if (connecting) ConnectDialog(app, settings.sync?.repo) { connecting = false }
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
private fun Rail(dest: Dest, onDest: (Dest) -> Unit) {
    Column(
        Modifier.width(RailWidth).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainer)
            .windowInsetsPadding(WindowInsets.systemBars).padding(top = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("D", style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 16.dp))
        Dest.entries.forEach { d ->
            if (d == Dest.Settings) Box(Modifier.weight(1f))
            NavigationRailItem(selected = d == dest, onClick = { onDest(d) }, icon = { Icon(d.icon, contentDescription = null) }, label = { Text(d.title()) })
        }
        Box(Modifier.padding(bottom = 12.dp))
    }
}

/** A bottom-bar label on one line: shrinks to fit narrow phones instead of wrapping ("Schedul / e"). */
@Composable
internal fun NavLabel(text: String) {
    val style = MaterialTheme.typography.labelMedium
    Text(
        text,
        maxLines = 1,
        softWrap = false,
        style = style,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}
