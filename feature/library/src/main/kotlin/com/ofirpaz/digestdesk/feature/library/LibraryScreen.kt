package com.ofirpaz.digestdesk.feature.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.ImeAction
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.core.model.LibraryEdition
import com.ofirpaz.digestdesk.core.model.LibraryFilter
import com.ofirpaz.digestdesk.core.model.LibraryMonth

/** The widest the list grows. Wider screens centre it instead of stretching cards across the display. */
private val MaxListWidth = 720.dp

/**
 * The library: every edition, newest first, grouped by month, with filters and offline search.
 * It never blocks on a spinner: while storage opens it shows placeholder cards of the real shape.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
public fun LibraryScreen(
    state: LibraryUiState,
    onQuery: (String) -> Unit,
    onSearchOpen: (Boolean) -> Unit,
    onFilter: (LibraryFilter) -> Unit,
    onOpen: (LibraryEdition) -> Unit,
    onToggleRead: (LibraryEdition) -> Unit,
    onImport: () -> Unit,
    onMessageShown: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    selectedId: String? = null,
    status: LibraryStatus? = null,
    onRefresh: (() -> Unit)? = null,
    quizLabels: Map<String, QuizLabel> = emptyMap(),
    onConnect: (() -> Unit)? = null,
    topContent: (@Composable () -> Unit)? = null,
    subjects: Map<String, List<String>> = emptyMap(),
    extraMenu: @Composable (dismiss: () -> Unit) -> Unit = {},
) {
    val snackbar = remember { SnackbarHostState() }
    var toggled by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(setOf<String>()) }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            onMessageShown()
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = status?.refreshing == true,
            onRefresh = { onRefresh?.invoke() },
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.widthIn(max = MaxListWidth).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "header") {
                    Header(state, status, onQuery, onSearchOpen, onImport, onRefresh, extraMenu)
                }
                if (topContent != null) item(key = "top") { topContent() }
                // Filters only make sense once there is something to filter.
                if (!state.storageError && (state.loading || state.totalEditions > 0)) {
                    item(key = "filters") {
                        FilterRow(state.filter, onFilter)
                    }
                }
                when {
                    state.storageError -> item(key = "error") { StorageError() }
                    state.loading -> items(3, key = { "skeleton-$it" }) { SkeletonCard() }
                    state.totalEditions == 0 -> item(key = "empty") { EmptyLibrary(onImport, state.importing, onConnect, status?.syncing == true) }
                    state.shownEditions == 0 -> item(key = "none") { NoMatches(state) }
                    else -> state.months.forEachIndexed { index, month ->
                        // "Quiz to do" leaves out quizzes already answered or sent.
                        val shown = if (state.filter == LibraryFilter.QuizToDo) month.editions.filter { quizLabels[it.id]?.done != true } else month.editions
                        if (shown.isEmpty()) return@forEachIndexed
                        // The two newest months are open; older ones fold into one line each, so the list stays short
                        // however many editions there are. A search or a filter shows everything that matches.
                        val narrowed = state.query.isNotBlank() || state.filter != LibraryFilter.All
                        val open = narrowed || month.key in toggled != (index < 2) || shown.any { it.id == selectedId }
                        item(key = "month-${month.key}") {
                            MonthHeader(month, shown.size, open, collapsible = !narrowed) {
                                toggled = if (month.key in toggled) toggled - month.key else toggled + month.key
                            }
                        }
                        if (open) items(shown, key = { it.id }) { edition ->
                            EditionCard(edition, quizLabels[edition.id], subjects[edition.id].orEmpty(), selected = edition.id == selectedId, onClick = { onOpen(edition) }, onLongClick = { onToggleRead(edition) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(
    state: LibraryUiState,
    status: LibraryStatus?,
    onQuery: (String) -> Unit,
    onSearchOpen: (Boolean) -> Unit,
    onImport: () -> Unit,
    onRefresh: (() -> Unit)?,
    extraMenu: @Composable (dismiss: () -> Unit) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(top = 12.dp)) {
                Text("ML PAPER DIGEST", style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "Library",
                    style = DeskTheme.type.readingDisplay,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                if (status != null) {
                    Text(
                        status.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status.problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp).let { m -> status.onClick?.let { m.clickable(onClick = it) } ?: m },
                    )
                }
            }
            IconButton(onClick = { onSearchOpen(!state.searchOpen) }, modifier = Modifier.size(48.dp)) {
                Icon(
                    if (state.searchOpen) Icons.Default.Close else Icons.Default.Search,
                    contentDescription = if (state.searchOpen) "Close search" else "Search editions",
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (onRefresh != null) DropdownMenuItem(text = { Text("Sync now") }, onClick = { menuOpen = false; onRefresh() })
                    DropdownMenuItem(text = { Text("Import editions…") }, onClick = { menuOpen = false; onImport() })
                    extraMenu { menuOpen = false }
                }
            }
        }
        if (state.searchOpen) SearchField(state.query, onQuery)
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        placeholder = { Text("Search titles, papers and text") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) { Icon(Icons.Default.Close, contentDescription = "Clear search") }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {}),
    )
}

@Composable
private fun FilterRow(selected: LibraryFilter, onFilter: (LibraryFilter) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LibraryFilter.entries.forEach { f ->
            val on = f == selected
            FilterChip(
                selected = on,
                onClick = { onFilter(f) },
                label = { Text(f.label) },
                leadingIcon = if (on) {
                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                } else {
                    null
                },
            )
        }
    }
}

@Composable
private fun MonthHeader(month: LibraryMonth, count: Int, open: Boolean, collapsible: Boolean, onToggle: () -> Unit) {
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 0f else -90f, label = "month")
    Column(
        Modifier.padding(top = 12.dp).let { if (collapsible) it.clickable(role = Role.Button, onClickLabel = if (open) "Fold this month" else "Show this month", onClick = onToggle) else it },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { heading() }) {
            Text(month.title.uppercase(), style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (collapsible) {
                Text(if (count == 1) "1 edition" else "$count editions", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(
                    androidx.compose.material.icons.Icons.Default.KeyboardArrowDown, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turn },
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditionCard(edition: LibraryEdition, quiz: QuizLabel?, subjects: List<String>, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val readState = when {
        edition.read -> "Read"
        edition.progress >= 0.02f -> "${(edition.progress * 100).toInt()} percent read"
        else -> "Unread"
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, role = Role.Button)
            .semantics(mergeDescendants = true) { stateDescription = readState },
        shape = RoundedCornerShape(16.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(edition.kicker, style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                edition.title,
                style = MaterialTheme.typography.titleLarge.copy(lineBreak = LineBreak.Heading),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (edition.dek.isNotEmpty()) {
                Text(
                    edition.dek,
                    style = DeskTheme.type.readingBody.copy(fontSize = 16.sp, lineHeight = 24.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (subjects.isNotEmpty()) Subjects(subjects)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    readingTime(edition),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (quiz != null) QuizChip(quiz)
                ReadBadge(edition)
            }
        }
    }
}

/** Shows read state with a symbol and a word, never colour alone. */
@Composable
private fun ReadBadge(edition: LibraryEdition) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.clearAndSetSemantics { },
    ) {
        when {
            edition.read -> {
                Icon(Icons.Default.Check, contentDescription = null, tint = DeskTheme.colors.you, modifier = Modifier.size(16.dp))
                Text("Read", style = MaterialTheme.typography.labelMedium, color = DeskTheme.colors.you)
            }
            edition.progress >= 0.02f -> {
                CircularProgressIndicator(
                    progress = { edition.progress },
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                )
                Text("${(edition.progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            else -> Text("Unread", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun readingTime(e: LibraryEdition): String = when {
    e.visibleMinutes == null -> ""
    e.fullMinutes != null && e.fullMinutes != e.visibleMinutes -> "${e.visibleMinutes}–${e.fullMinutes} min"
    else -> "${e.visibleMinutes} min"
}

/** The edition's subjects as small tags: what it's about, at a glance. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Subjects(subjects: List<String>) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.semantics { contentDescription = "Subjects: " + subjects.joinToString(", ") },
    ) {
        subjects.take(4).forEach { s ->
            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant) {
                Text(s, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp).clearAndSetSemantics { })
            }
        }
    }
}

@Composable
private fun QuizChip(q: QuizLabel) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (q.done) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (q.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(q.text, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

/** The quiz state on a card: "Quiz to do", "Quiz 2 of 3", "Quiz 4/5 · feedback". [done] means nothing left to answer. */
public data class QuizLabel(val text: String, val done: Boolean)

/** The quiet sync line under the title. */
public data class LibraryStatus(
    val text: String,
    val problem: Boolean = false,
    val refreshing: Boolean = false,
    val syncing: Boolean = false,
    val onClick: (() -> Unit)? = null,
)

// ---- States other than a list -----------------------------------------------------------------

@Composable
private fun SkeletonCard() {
    val block = MaterialTheme.colorScheme.outlineVariant
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp).semantics { contentDescription = "Loading editions" }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.height(10.dp).fillMaxWidth(0.35f).background(block, RoundedCornerShape(5.dp)))
            Box(Modifier.height(20.dp).fillMaxWidth(0.9f).background(block, RoundedCornerShape(6.dp)))
            Box(Modifier.height(20.dp).fillMaxWidth(0.6f).background(block, RoundedCornerShape(6.dp)))
            Box(Modifier.height(14.dp).fillMaxWidth(0.8f).background(block, RoundedCornerShape(6.dp)))
        }
    }
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit, importing: Boolean, onConnect: (() -> Unit)?, syncing: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(if (syncing) "Getting your editions…" else "No editions yet", style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.onBackground)
        Text(
            if (onConnect != null) "Connect your private digest repo on GitHub and editions arrive by themselves. Everything is stored on this phone, encrypted."
            else "New editions arrive here after each digest run. Everything is stored on this phone, encrypted.",
            style = DeskTheme.type.readingBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
            if (onConnect != null) Button(onClick = onConnect) { Text("Connect") }
            androidx.compose.material3.OutlinedButton(onClick = onImport, enabled = !importing) { Text(if (importing) "Importing…" else "Import a zip") }
        }
    }
}

@Composable
private fun NoMatches(state: LibraryUiState) {
    val (title, hint) = when {
        state.query.isNotBlank() -> "Nothing matches “${state.query.trim()}”" to "Try fewer or different words. Search covers titles, papers, authors and the full text."
        state.filter == LibraryFilter.Unread -> "Nothing unread" to "You're all caught up."
        else -> "No ${state.filter.label.lowercase()} yet" to "They will appear here when they arrive."
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.onBackground)
        Text(hint, style = DeskTheme.type.readingBody, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StorageError() {
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Encrypted storage couldn't be opened", style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.error)
        Text(
            "Nothing was changed or sent anywhere. Close and reopen the app. If it keeps happening, clear the app's storage in Android settings, then import your editions again.",
            style = DeskTheme.type.readingBody,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
