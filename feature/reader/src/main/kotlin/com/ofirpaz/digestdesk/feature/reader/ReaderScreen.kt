package com.ofirpaz.digestdesk.feature.reader

import android.content.ActivityNotFoundException
import androidx.core.net.toUri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.core.model.OutlineItem
import com.ofirpaz.digestdesk.core.model.OutlineKind
import com.ofirpaz.digestdesk.core.reader.ReaderController
import com.ofirpaz.digestdesk.core.reader.ReaderEvent
import com.ofirpaz.digestdesk.core.reader.ReaderEvents
import com.ofirpaz.digestdesk.core.reader.ReaderWebView
import kotlinx.coroutines.runBlocking

/**
 * Reads one edition. [store] opens the encrypted storage. Switching to an older or newer edition only
 * calls [onOpenEdition]; the same page is reused, so nothing reloads.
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
    debuggable: Boolean = false,
    extraMenu: @Composable (dismiss: () -> Unit) -> Unit = {},
) {
    val context = LocalContext.current
    val vm: ReaderViewModel = viewModel(factory = viewModelFactory { initializer { ReaderViewModel(store) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val textSize by vm.textSize.collectAsStateWithLifecycle()

    // The page asks for editions by id; the pages are decrypted into memory on a web view thread.
    val controller = remember { ReaderController(editionHtml = { id -> runBlocking { store().editionHtml(id) } }, debuggable = debuggable) }
    var generation by remember { mutableIntStateOf(0) }
    var barVisible by remember { mutableStateOf(true) }
    var outlineOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    var shellSeen by remember { mutableStateOf(false) }
    var barListening by remember { mutableStateOf(false) }
    var readyId by remember { mutableStateOf<String?>(null) }

    // ---- what to show ----
    LaunchedEffect(editionId) { vm.open(editionId) }
    LaunchedEffect(state.request?.serial) {
        // Ignore a request left over from an earlier visit; only the edition on screen matters.
        state.request?.takeIf { it.id == editionId }?.let { controller.load(it.id, it.anchor, it.nav) }
    }

    // If the page never reports the edition as ready, say which step stalled rather than leaving a blank screen.
    LaunchedEffect(state.request?.serial, generation) {
        val wanted = state.request?.takeIf { it.id == editionId } ?: return@LaunchedEffect
        kotlinx.coroutines.delay(8_000)
        if (readyId != wanted.id) {
            snackbar.showSnackbar(
                if (shellSeen) "The reader started but couldn't load this edition" else "The reader page didn't start",
                duration = androidx.compose.material3.SnackbarDuration.Long,
            )
        }
    }

    // ---- appearance: colours, text size and safe areas go to the page as CSS ----
    val palette = DeskTheme.palette
    // Runs during composition, before the web view exists, so it is created with the right background (no flash).
    remember(palette) { controller.setTheme(palette); palette }

    val density = LocalDensity.current
    val widthDp = LocalConfiguration.current.screenWidthDp
    val sizeSp = textSize ?: TextSizes.defaultFor(widthDp)
    LaunchedEffect(sizeSp, density.fontScale) { controller.setFontSize(sizeSp * density.fontScale) }

    val direction = LocalLayoutDirection.current
    val insets = WindowInsets.safeDrawing
    val top = with(density) { insets.getTop(this).toDp() } + ReaderTopBarHeight
    val bottom = with(density) { insets.getBottom(this).toDp() }
    val left = with(density) { insets.getLeft(this, direction).toDp() }
    val right = with(density) { insets.getRight(this, direction).toDp() }
    LaunchedEffect(top, bottom, left, right) { controller.setInsets(top.value, bottom.value, left.value, right.value) }

    // ---- bars: away while reading down, back on a scroll up or at the top ----
    // Opening restores the saved place by scrolling. That is not the reader scrolling, so the bar waits for the
    // edition to be ready and settle before it starts reacting.
    LaunchedEffect(readyId, editionId) {
        barListening = false
        barVisible = true
        if (readyId == editionId) {
            kotlinx.coroutines.delay(450)
            barListening = true
        }
    }
    LaunchedEffect(controller, density) {
        var travelled = 0
        val hideAfter = (48 * density.density).toInt()
        val showAfter = (24 * density.density).toInt()
        controller.scrollDeltas.collect { dy ->
            if (!barListening) { travelled = 0; return@collect }
            if ((dy > 0) != (travelled > 0)) travelled = 0           // changed direction: start counting again
            travelled += dy
            if (travelled > hideAfter) barVisible = false
            if (travelled < -showAfter) barVisible = true
        }
    }
    LaunchedEffect(state.progress) { if (state.progress < 0.005f) barVisible = true }

    // ---- messages from the page ----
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
        BackHandler(enabled = !outlineOpen) { vm.flush(); navigation.onBack() }
    }

    ReaderChrome(
        kicker = state.kicker.ifEmpty { hint?.kicker.orEmpty() },
        title = state.title.ifEmpty { hint?.title.orEmpty() },
        progress = if (state.loading) hint?.progress ?: 0f else state.progress,
        barVisible = barVisible || outlineOpen,
        read = if (state.loading) hint?.read ?: false else state.read,
        textSizeSp = sizeSp,
        navigation = if (navigation is ReaderNavigation.Back) ReaderNavigation.Back { vm.flush(); navigation.onBack() } else navigation,
        onOutline = { outlineOpen = true },
        onTextSize = { vm.stepTextSize(it, TextSizes.defaultFor(widthDp)) },
        onToggleRead = { vm.setRead(!state.read) },
        snackbar = snackbar,
        modifier = modifier,
        extraMenu = extraMenu,
    ) {
        // A new key builds a fresh web view after a renderer crash.
        key(generation) { ReaderWebView(controller, Modifier.fillMaxSize()) }
        if (state.missing) MissingEdition((navigation as? ReaderNavigation.Back)?.onBack)
    }

    if (outlineOpen) {
        OutlineSheet(
            items = state.outline,
            onPick = { item ->
                outlineOpen = false
                barVisible = false
                controller.scrollToBlock(item.blockIndex)
            },
            onDismiss = { outlineOpen = false },
        )
    }
}

@Composable
private fun MissingEdition(onBack: (() -> Unit)?) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text("This edition isn't on this phone", style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.onBackground)
        Text(
            "It may have been removed. Go back to the library and import it again.",
            style = DeskTheme.type.readingBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (onBack != null) androidx.compose.material3.TextButton(onClick = onBack) { Text("Back to library") }
    }
}

/** A list of the edition's sections. Tapping one jumps there. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OutlineSheet(items: List<OutlineItem>, onPick: (OutlineItem) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState()) {
        Text(
            "In this edition",
            style = DeskTheme.type.kicker,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(items) { item ->
                Row(
                    Modifier.fillMaxWidth()
                        .clickable(role = Role.Button) { onPick(item) }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(item.kind.shortLabel(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                    Text(item.title, style = MaterialTheme.typography.titleMedium.copy(fontFamily = com.ofirpaz.digestdesk.core.designsystem.DeskFonts.ReadingText), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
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

/** What the library already knows about an edition, so the reader's bar can show it from the first frame. */
public data class ReaderHint(
    public val kicker: String,
    public val title: String,
    public val progress: Float,
    public val read: Boolean,
)
