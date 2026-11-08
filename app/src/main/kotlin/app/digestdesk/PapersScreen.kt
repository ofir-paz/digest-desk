package app.digestdesk

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.digestdesk.core.data.EditionRef
import app.digestdesk.core.data.PaperInEdition
import app.digestdesk.core.data.SavedPaper
import app.digestdesk.core.designsystem.DeskIcons
import app.digestdesk.core.designsystem.DeskTheme
import app.digestdesk.core.model.PaperJson
import app.digestdesk.core.designsystem.DeskFonts

/** Saved papers (the default) and every paper across editions, with field filters, search and Zotero. */
@Composable
fun PapersScreen(vm: DeskViewModel, onOpenSection: (editionId: String, block: Int?) -> Unit, modifier: Modifier = Modifier) {
    val saved by vm.saved.collectAsStateWithLifecycle()
    val all by vm.allPapers.collectAsStateWithLifecycle()
    val busy by vm.zoteroBusy.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    PapersContent(saved, all, busy, settings.zoteroUser != null, vm::unsave, { p, on -> vm.setSaved(p, on) }, { vm.addToZotero(it) }, onOpenSection, modifier)
}

@Composable
fun PapersContent(
    saved: List<SavedPaper>,
    all: List<PaperInEdition>,
    busy: Set<String>,
    zoteroOn: Boolean,
    onUnsave: (SavedPaper) -> Unit,
    onSetSaved: (PaperInEdition, Boolean) -> Unit,
    onZotero: (List<SavedPaper>) -> Unit,
    onOpenSection: (editionId: String, block: Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showAll by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var field by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }

    val savedPids = saved.map { it.pid }.toSet()
    fun matches(p: PaperJson): Boolean {
        val q = query.trim().lowercase()
        return (field == null || p.field == field) &&
            (q.isEmpty() || listOf(p.title, p.authors, p.lab, p.field, p.venue).any { it.lowercase().contains(q) })
    }
    val fields = (if (showAll) all.map { it.paper.paper.field } else saved.map { it.paper.field }).filter { it.isNotBlank() }.groupingBy { it }.eachCount()
        .entries.sortedByDescending { it.value }.map { it.key }
    val blockOf = remember(all) { all.associate { (it.paper.key to it.edition.id) to it.paper.blockIndex } }

    val nouns = LocalNouns.current
    DeskList(
        title = nouns.tab,
        subtitle = if (showAll) "${all.distinctBy { it.paper.key }.size} ${nouns.many} across your editions" else "${saved.size} saved",
        modifier = modifier,
        actions = {
            IconButton(onClick = { searching = !searching; if (!searching) query = "" }, modifier = Modifier.size(48.dp)) {
                Icon(if (searching) Icons.Default.Close else Icons.Default.Search, contentDescription = if (searching) "Close search" else "Search ${nouns.many}")
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.MoreVert, contentDescription = "More options") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Add all saved to Zotero") },
                        enabled = saved.any { !it.zotero },
                        onClick = { menu = false; onZotero(saved) },
                    )
                    DropdownMenuItem(
                        text = { Text("Copy identifiers for Zotero") },
                        onClick = {
                            menu = false
                            copyText(context, "Paper identifiers", saved.joinToString("\n") { identifier(it.paper) })
                        },
                    )
                }
            }
        },
    ) {
        item(key = "controls") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (searching) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(if (nouns.one == "paper") "Title, author, lab or venue" else "Title, author or source") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    )
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !showAll, onClick = { showAll = false; field = null }, label = { Text("Saved") })
                    FilterChip(selected = showAll, onClick = { showAll = true; field = null }, label = { Text("All ${nouns.many}") })
                }
                if (fields.size > 1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        fields.forEach { f -> FilterChip(selected = field == f, onClick = { field = if (field == f) null else f }, label = { Text(f) }) }
                    }
                }
            }
        }
        if (!showAll) {
            val shown = saved.filter { matches(it.paper) }
            if (saved.isEmpty()) {
                item(key = "empty") {
                    Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Nothing saved yet", style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.onBackground)
                        Muted("Tap the bookmark next to a heading while reading, or save from All ${nouns.many}. What you save also tells your digest what you care about.")
                    }
                }
            }
            items(shown, key = { "s-" + it.pid }) { p ->
                PaperRow(
                    paper = p.paper, edition = p.edition, saved = true,
                    zotero = if (p.zotero) ZoteroState.Added else if (p.pid in busy) ZoteroState.Busy else if (zoteroOn) ZoteroState.Can else ZoteroState.None,
                    onSave = { onUnsave(p) },
                    onOpen = { p.edition?.let { e -> onOpenSection(e.id, blockOf[p.pid to e.id]) } },
                    onZotero = { onZotero(listOf(p)) },
                )
            }
        } else {
            val shown = all.filter { matches(it.paper.paper) }
            items(shown, key = { "a-" + it.edition.id + "-" + it.paper.key }) { p: PaperInEdition ->
                PaperRow(
                    paper = p.paper.paper, edition = p.edition, saved = p.paper.key in savedPids, zotero = ZoteroState.None,
                    onSave = { onSetSaved(p, p.paper.key !in savedPids) },
                    onOpen = { onOpenSection(p.edition.id, p.paper.blockIndex) },
                    onZotero = {},
                )
            }
        }
    }
}

enum class ZoteroState { None, Can, Busy, Added }

@Composable
private fun PaperRow(
    paper: PaperJson,
    edition: EditionRef?,
    saved: Boolean,
    zotero: ZoteroState,
    onSave: () -> Unit,
    onOpen: () -> Unit,
    onZotero: () -> Unit,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    DeskCard(Modifier.clickable(role = Role.Button, onClickLabel = "Go to this paper in its edition", onClick = onOpen)) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (paper.slot.isNotBlank()) Tag(paper.slot, strong = paper.slot == "FRESH")
                    if (edition != null) Text(editionKicker(edition.kind, edition.n, edition.date), style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(paper.title, style = MaterialTheme.typography.titleMedium.copy(fontFamily = DeskFonts.ReadingText), color = MaterialTheme.colorScheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val who = listOf(paper.authors, paper.lab).filter { it.isNotBlank() }.joinToString(" · ")
                if (who.isNotBlank()) Muted(who)
                val where = listOf(paper.field, paper.venue).filter { it.isNotBlank() }.joinToString(" · ")
                if (where.isNotBlank()) Text(where, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                when (zotero) {
                    ZoteroState.Added -> Tag("✓ In Zotero")
                    ZoteroState.Busy -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp); Muted("Adding to Zotero…")
                    }
                    ZoteroState.Can -> OutlinedButton(onClick = onZotero, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 0.dp)) { Text("Add to Zotero") }
                    ZoteroState.None -> Unit
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onSave) {
                    Icon(
                        if (saved) DeskIcons.Bookmark else DeskIcons.BookmarkBorder,
                        contentDescription = if (saved) "Saved. Tap to unsave" else "Save",
                        tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Paper options") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        val url = paper.url.ifBlank { if (paper.arxiv.isNotBlank()) "https://arxiv.org/abs/${paper.arxiv}" else "" }
                        if (url.isNotBlank()) DropdownMenuItem(text = { Text(if (paper.arxiv.isNotBlank()) "Open on arXiv" else "Open the paper") }, leadingIcon = { Icon(DeskIcons.OpenInNew, null) }, onClick = { menu = false; openWeb(context, url) })
                        DropdownMenuItem(text = { Text("Go to it in the edition") }, onClick = { menu = false; onOpen() })
                        DropdownMenuItem(text = { Text("Copy identifier") }, leadingIcon = { Icon(DeskIcons.Copy, null) }, onClick = { menu = false; copyText(context, "Paper identifier", identifier(paper)) })
                    }
                }
            }
        }
    }
}

/** What Zotero's "Add by identifier" understands: the arXiv DOI, or the address. */
private fun identifier(p: PaperJson): String = if (p.arxiv.isNotBlank()) "10.48550/arXiv.${p.arxiv}" else p.url
