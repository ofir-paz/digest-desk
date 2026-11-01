package com.ofirpaz.digestdesk.feature.reader

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ofirpaz.digestdesk.core.designsystem.DeskFonts
import com.ofirpaz.digestdesk.core.designsystem.DeskIcons
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.core.designsystem.ThemeMode
import com.ofirpaz.digestdesk.core.model.OutlineItem
import com.ofirpaz.digestdesk.core.model.OutlineKind
import com.ofirpaz.digestdesk.core.reader.ReaderController
import com.ofirpaz.digestdesk.core.reader.ReaderEvent
import com.ofirpaz.digestdesk.core.reader.ReaderEvents
import com.ofirpaz.digestdesk.core.reader.ReaderWebView
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.derivedStateOf
import kotlinx.coroutines.runBlocking
import java.util.Locale

/** The web Desk's address for an edition; what email links point at, and what "Share link" sends. */
public fun webDeskLink(editionId: String): String = "https://claude.ai/artifact/MDLJ8Dg48Aqg9LGU1E331S#$editionId"

/**
 * Reads one edition. [store] opens the encrypted storage. Switching to an older or newer edition only
 * calls [onOpenEdition]; the same page is reused, so nothing reloads. [jumpToBlock], when set, scrolls to
 * that block once the edition is shown (used to open a paper's section or the quiz).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun ReaderScreen(
    editionId: String,
    store: suspend () -> ReaderStore,
    navigation: ReaderNavigation,
    onOpenEdition: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: ReaderHint? = null,
    theme: ThemeMode = ThemeMode.System,
    onTheme: (ThemeMode) -> Unit = {},
    jumpToBlock: Int? = null,
    onJumpDone: () -> Unit = {},
    debuggable: Boolean = false,
    extraMenu: @Composable (dismiss: () -> Unit) -> Unit = {},
) {
    val context = LocalContext.current
    val view = LocalView.current
    val vm: ReaderViewModel = viewModel(factory = viewModelFactory { initializer { ReaderViewModel(store) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val textSize by vm.textSize.collectAsStateWithLifecycle()
    val helpers by vm.helpers.collectAsStateWithLifecycle()
    val liveProgress = vm.progress.collectAsStateWithLifecycle()   // read only inside lambdas, so scrolling redraws just the progress line

    // The page asks for editions by id; the pages are decrypted into memory on a web view thread.
    val controller = remember { ReaderController(editionHtml = { id -> runBlocking { store().editionHtml(id) } }, debuggable = debuggable) }
    var generation by remember { mutableIntStateOf(0) }
    var barVisible by remember { mutableStateOf(true) }
    var outlineOpen by remember { mutableStateOf(false) }
    var textOpen by remember { mutableStateOf(false) }
    var focusOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    var shellSeen by remember { mutableStateOf(false) }
    var readyId by remember { mutableStateOf<String?>(null) }
    var peek by remember { mutableIntStateOf(0) }

    // ---- what to show ----
    LaunchedEffect(editionId) { vm.open(editionId) }
    LaunchedEffect(state.request?.serial) {
        // Ignore a request left over from an earlier visit; only the edition on screen matters.
        state.request?.takeIf { it.id == editionId }?.let { controller.load(it.id, it.anchor, it.nav) }
    }
    LaunchedEffect(editionId) {
        try {
            // Only real changes reach the page: other writes to the same tables re-emit identical data.
            store().observeExtras(editionId).distinctUntilChanged().collect { extras -> extras?.let(controller::setExtras) }
        } catch (_: Exception) {
            // Saves and quizzes just don't show; reading still works.
        }
    }
    LaunchedEffect(readyId, jumpToBlock) {
        val target = jumpToBlock ?: return@LaunchedEffect
        if (readyId == editionId) {
            // A negative target means "the quiz".
            val block = if (target >= 0) target else state.outline.lastOrNull { it.kind == OutlineKind.Quiz }?.blockIndex
            block?.let(controller::scrollToBlock)
            onJumpDone()
        }
    }

    // If the page never reports the edition as ready, say which step stalled rather than leaving a blank screen.
    LaunchedEffect(state.request?.serial, generation) {
        val wanted = state.request?.takeIf { it.id == editionId } ?: return@LaunchedEffect
        delay(8_000)
        if (readyId != wanted.id) {
            snackbar.showSnackbar(
                if (shellSeen) "The reader started but couldn't load this edition" else "The reader page didn't start",
                duration = SnackbarDuration.Long,
            )
        }
    }

    // ---- appearance: colours, text size, helpers and safe areas go to the page as CSS ----
    val palette = DeskTheme.palette
    // Runs during composition, before the web view exists, so it is created with the right background (no flash).
    remember(palette) { controller.setTheme(palette); palette }
    remember(helpers) { controller.setHelpers(helpers.toPage()); controller.setMeasure(helpers.measure); helpers }

    val density = LocalDensity.current
    val widthDp = LocalConfiguration.current.screenWidthDp
    val sizeSp = textSize ?: TextSizes.defaultFor(widthDp)
    LaunchedEffect(sizeSp, density.fontScale) { controller.setFontSize(sizeSp * density.fontScale) }

    val distractionFree = helpers.enabled && helpers.distractionFree
    val wide = navigation is ReaderNavigation.Sidebar
    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.safeDrawing   // includes the camera cutout, which stays when the status bar hides
    val top = with(density) { insets.getTop(this).toDp() } + if (distractionFree) 8.dp else readerTopBarHeight(wide)
    val bottom = with(density) { insets.getBottom(this).toDp() }
    val left = with(density) { insets.getLeft(this, direction).toDp() }
    val right = with(density) { insets.getRight(this, direction).toDp() } + if (wide && !distractionFree) ReaderActionRailWidth else 0.dp
    LaunchedEffect(top, bottom, left, right) { controller.setInsets(top.value, bottom.value, left.value, right.value) }

    // Distraction-free: system bars away too; a swipe from the edge shows them for a moment.
    DisposableEffect(distractionFree) {
        val window = (context as? Activity)?.window
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        if (distractionFree && bars != null) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    LaunchedEffect(peek) {
        if (peek > 0) { barVisible = true; delay(4_000); if (distractionFree) barVisible = false }
    }

    // ---- bars: they stay put while reading. Only distraction-free mode puts them away. ----
    LaunchedEffect(distractionFree) {
        if (!distractionFree) barVisible = true else { delay(1_200); barVisible = false }
    }

    // ---- read aloud ----
    val speech = remember { Speech(context) }
    val speaking by speech.state
    DisposableEffect(speech) { onDispose { speech.shutdown() } }
    LaunchedEffect(speech) { speech.highlights.collect { controller.speakAt(it) } }
    LaunchedEffect(speaking) { if (speaking == Speech.State.Idle) controller.speakEnd() }
    LaunchedEffect(helpers.speechRate) { speech.rate = helpers.speechRate }
    LaunchedEffect(editionId) { speech.stop() }
    val readAloud = {
        controller.sentences { list ->
            if (list.isEmpty()) {
                Toast.makeText(context, "Nothing to read from here", Toast.LENGTH_SHORT).show()
            } else {
                speech.start(list)
            }
        }
    }

    // ---- focus timer ----
    var timerLeft by remember { mutableIntStateOf(-1) }
    var timerDone by remember { mutableStateOf(false) }
    var timerRound by remember { mutableIntStateOf(0) }
    val timerOn = helpers.enabled && helpers.timer
    LaunchedEffect(timerOn, helpers.timerMinutes, timerRound) {
        if (!timerOn) { timerLeft = -1; return@LaunchedEffect }
        timerLeft = helpers.timerMinutes * 60
        while (timerLeft > 0) { delay(1_000); timerLeft-- }
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        timerDone = true
    }

    // ---- messages from the page ----
    val currentHelpers by rememberUpdatedState(helpers)
    LaunchedEffect(controller) {
        controller.events.collect { event ->
            when (event) {
                is ReaderEvent.Position -> vm.onPosition(event)
                is ReaderEvent.Link -> openWebLink(context, event.url)
                is ReaderEvent.OpenEdition -> { vm.flush(); onOpenEdition(event.id) }
                is ReaderEvent.Failed -> snackbar.showSnackbar("Couldn't show this edition (${event.what})")
                ReaderEvent.RendererGone -> {
                    // The web view's process died. Rebuild it and come back to the same place.
                    state.request?.let { controller.load(it.id, vm.lastAnchor, it.nav) }
                    generation++
                }
                is ReaderEvent.Ready -> readyId = event.id
                ReaderEvent.ShellReady -> shellSeen = true
                is ReaderEvent.Save -> { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); vm.setSaved(event.key, event.on) }
                is ReaderEvent.Mcq -> vm.answerMcq(event.quiz, event.question, event.letter)
                is ReaderEvent.Draft -> vm.saveDraft(event.quiz, event.question, event.text)
                is ReaderEvent.Submit -> vm.submit(event.quiz)
            }
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it); vm.onMessageShown() }
    }

    // ---- lifecycle ----
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.flush(); controller.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { controller.resume() }
    DisposableEffect(controller) {
        onDispose { vm.flush(); controller.release() }
    }
    if (navigation is ReaderNavigation.Back) {
        BackHandler(enabled = !outlineOpen && !textOpen && !focusOpen) { vm.flush(); navigation.onBack() }
    }

    // Read through derivedStateOf: the screen recomposes when the minute changes, not on every scroll report.
    val minutesLeft by remember(state.minutes) {
        derivedStateOf {
            val p = liveProgress.value
            state.minutes?.takeIf { p > 0.02f }?.let { m -> kotlin.math.ceil(m * (1f - p)).toInt() }
        }
    }
    val kicker = buildString {
        append(state.kicker.ifEmpty { hint?.kicker.orEmpty() })
        minutesLeft?.takeIf { it > 0 }?.let { append(" · ≈ $it min left") }
        if (timerLeft >= 0) append(" · ⏱ ${timerLeft / 60}:${"%02d".format(timerLeft % 60)}")
    }

    val nav = when (navigation) {
        is ReaderNavigation.Back -> ReaderNavigation.Back { vm.flush(); navigation.onBack() }
        is ReaderNavigation.Sidebar -> navigation.copy(onClose = { vm.flush(); navigation.onClose() })
    }
    ReaderChrome(
        kicker = kicker,
        title = state.title.ifEmpty { hint?.title.orEmpty() },
        progress = { if (state.loading) hint?.progress ?: 0f else liveProgress.value },
        barVisible = barVisible || outlineOpen,
        read = if (state.loading) hint?.read ?: false else state.read,
        navigation = nav,
        actions = ReaderActions(
            onOutline = { outlineOpen = true },
            onText = { textOpen = true },
            onFocus = { focusOpen = true },
            onToggleHelpers = {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                vm.setHelpers(currentHelpers.copy(enabled = !currentHelpers.enabled))
            },
            onReadAloud = { readAloud() },
            onToggleRead = { vm.setRead(!state.read) },
            onShare = { share(context, state.title, editionId) },
        ),
        helpersOn = helpers.enabled && helpers.anyOn,
        snackbar = snackbar,
        modifier = modifier,
        extraMenu = extraMenu,
        bottomBar = {
            if (speaking != Speech.State.Idle) {
                SpeechBar(
                    speaking = speaking == Speech.State.Speaking,
                    rate = helpers.speechRate,
                    onPlayPause = { if (speaking == Speech.State.Speaking) speech.pause() else speech.resume() },
                    onStop = { speech.stop() },
                    onRate = { vm.setHelpers(currentHelpers.copy(speechRate = it)) },
                )
            }
        },
    ) {
        // A new key builds a fresh web view after a renderer crash.
        key(generation) { ReaderWebView(controller, Modifier.fillMaxSize()) }
        if (state.missing) MissingEdition(if (nav is ReaderNavigation.Back) nav.onBack else (nav as ReaderNavigation.Sidebar).onClose)
        if (distractionFree && !barVisible) {
            // Tap the top edge to bring the bar back for a moment.
            Box(Modifier.fillMaxWidth().height(28.dp).clickable(role = Role.Button, onClickLabel = "Show the top bar") { peek++ })
        }
    }

    if (outlineOpen) {
        OutlineSheet(
            items = state.outline,
            currentBlock = vm.lastAnchor?.block,
            onPick = { item ->
                outlineOpen = false
                controller.scrollToBlock(item.blockIndex)
            },
            onDismiss = { outlineOpen = false },
        )
    }
    if (textOpen) {
        TextSheet(
            prefs = helpers,
            onChange = vm::setHelpers,
            textSizeSp = sizeSp,
            onTextSize = { vm.stepTextSize(it, TextSizes.defaultFor(widthDp)) },
            theme = theme,
            onTheme = onTheme,
            wideScreen = wide,
            onDismiss = { textOpen = false },
        )
    }
    if (focusOpen) {
        FocusSheet(
            prefs = helpers,
            onChange = { next ->
                vm.setHelpers(next)
                // "Listen" is read-aloud: picking it starts reading from where you are.
                if (next.preset == "listen" && helpers.preset != "listen") { focusOpen = false; readAloud() }
            },
            onDismiss = { focusOpen = false },
        )
    }
    if (timerDone) {
        AlertDialog(
            onDismissRequest = { timerDone = false; timerRound++ },
            title = { Text("${helpers.timerMinutes} minutes of reading") },
            text = { Text("Take a 3-minute break?") },
            confirmButton = { TextButton(onClick = { timerDone = false; timerRound++ }) { Text("Keep going") } },
            dismissButton = { TextButton(onClick = { timerDone = false; vm.setHelpers(helpers.copy(timer = false)) }) { Text("Stop the timer") } },
        )
    }
}

@Composable
private fun SpeechBar(speaking: Boolean, rate: Float, onPlayPause: () -> Unit, onStop: () -> Unit, onRate: (Float) -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
        modifier = Modifier.padding(horizontal = 16.dp),
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(DeskIcons.Headphones, contentDescription = null, modifier = Modifier.padding(horizontal = 8.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
            IconButton(onClick = onPlayPause) {
                Icon(if (speaking) DeskIcons.Pause else Icons.Default.PlayArrow, contentDescription = if (speaking) "Pause reading aloud" else "Resume reading aloud")
            }
            TextButton(onClick = { onRate(((rate * 10).toInt() + 2).let { if (it > 20) 7 else it } / 10f) }) {
                Text("%.1f×".format(rate))
            }
            IconButton(onClick = onStop) { Icon(DeskIcons.Stop, contentDescription = "Stop reading aloud") }
        }
    }
}

/** Android text-to-speech, one sentence per utterance, so the page can highlight the one being read. */
private class Speech(context: android.content.Context) {
    enum class State { Idle, Speaking, Paused }

    val state = mutableStateOf(State.Idle)
    val highlights = kotlinx.coroutines.flow.MutableSharedFlow<Int>(extraBufferCapacity = 8)
    var rate = 1f
    private var sentences: List<String> = emptyList()
    private var at = 0
    private var ready = false
    private var pending: (() -> Unit)? = null
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        if (ready) {
            tts.language = Locale.US
            pending?.invoke()
        }
        pending = null
    }.apply {
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {
                val i = id.toIntOrNull() ?: return
                main.post { at = i; highlights.tryEmit(i) }
            }
            override fun onDone(id: String) {
                if (id.toIntOrNull() == sentences.lastIndex) main.post { if (state.value == State.Speaking) state.value = State.Idle }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) = Unit
        })
    }

    fun start(list: List<String>) {
        sentences = list
        at = 0
        speakFrom(0)
    }

    private fun speakFrom(index: Int) {
        val run = {
            tts.setSpeechRate(rate)
            tts.stop()
            for (i in index until sentences.size) tts.speak(sentences[i], TextToSpeech.QUEUE_ADD, null, i.toString())
            state.value = State.Speaking
        }
        if (ready) run() else pending = run
    }

    fun pause() { tts.stop(); state.value = State.Paused }
    fun resume() { speakFrom(at) }
    fun stop() { tts.stop(); state.value = State.Idle; sentences = emptyList() }
    fun shutdown() { tts.stop(); tts.shutdown() }
}

@Composable
private fun MissingEdition(onBack: (() -> Unit)?) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("This edition isn't on this phone", style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.onBackground)
        Text(
            "It may have been removed. Go back to the library and sync again.",
            style = DeskTheme.type.readingBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (onBack != null) TextButton(onClick = onBack) { Text("Back to library") }
    }
}

/** A list of the edition's sections. Tapping one jumps there. Sections already passed are ticked. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OutlineSheet(items: List<OutlineItem>, currentBlock: Int?, onPick: (OutlineItem) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        Text(
            "In this edition",
            style = DeskTheme.type.kicker,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        val current = currentBlock ?: -1
        val here = items.indexOfLast { it.blockIndex <= current }
        LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(items.size) { i ->
                val item = items[i]
                Row(
                    Modifier.fillMaxWidth()
                        .clickable(role = Role.Button) { onPick(item) }
                        .background(if (i == here) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f) else androidx.compose.ui.graphics.Color.Transparent)
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(item.kind.shortLabel(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp).size(width = 44.dp, height = 16.dp))
                    Text(item.title, style = MaterialTheme.typography.titleMedium.copy(fontFamily = DeskFonts.ReadingText), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                    if (i < here) Icon(Icons.Default.Check, contentDescription = "Read", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

internal fun OutlineKind.shortLabel(): String = when (this) {
    OutlineKind.Overview -> "TOP"
    OutlineKind.Deep -> "DEEP"
    OutlineKind.QuickTakes -> "QUICK"
    OutlineKind.AlsoMajor -> "ALSO"
    OutlineKind.Calendar -> "DATES"
    OutlineKind.DidYouKnow -> "FACT"
    OutlineKind.Quiz -> "QUIZ"
    OutlineKind.Other -> ""
}

private fun openWebLink(context: android.content.Context, url: String) {
    if (!ReaderEvents.isWebUrl(url)) return
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, url.toUri())
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No browser found to open this link", Toast.LENGTH_SHORT).show()
    }
}

private fun share(context: android.content.Context, title: String, id: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, "$title\n${webDeskLink(id)}")
    }
    context.startActivity(Intent.createChooser(send, null))
}

/** What the library already knows about an edition, so the reader's bar can show it from the first frame. */
public data class ReaderHint(
    public val kicker: String,
    public val title: String,
    public val progress: Float,
    public val read: Boolean,
)
