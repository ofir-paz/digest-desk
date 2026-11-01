package com.ofirpaz.digestdesk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ofirpaz.digestdesk.core.model.EditionDetail
import com.ofirpaz.digestdesk.core.model.LibraryEdition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Debug builds only, and temporary until the reader exists. It proves the whole pipeline on a real
 * phone: the edition was imported, its papers, outline and quiz were understood, and its page can be
 * decrypted from disk.
 */
@Composable
fun InspectDialog(app: DigestDeskApp, edition: LibraryEdition, onDismiss: () -> Unit) {
    var detail: EditionDetail? by remember { mutableStateOf(null) }
    var pageChars: Int? by remember { mutableStateOf(null) }
    var failed by remember { mutableStateOf(false) }

    LaunchedEffect(edition.id) {
        withContext(Dispatchers.IO) {
            runCatching {
                val repo = app.data.await().editions
                detail = repo.detail(edition.id)
                pageChars = repo.editionHtml(edition.id)?.length
            }.onFailure { failed = true }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(edition.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val d = detail
                when {
                    failed -> Text("Could not read this edition.", color = MaterialTheme.colorScheme.error)
                    d == null -> Text("Reading…")
                    else -> {
                        Text("Page decrypted from disk: ${pageChars?.let { "yes, $it characters" } ?: "NOT FOUND"}")
                        Text("Reading blocks: ${d.blockCount}")
                        Text("Papers (${d.papers.size}):", style = MaterialTheme.typography.titleSmall)
                        d.papers.forEach { Text("• ${it.paper.title}\n   ${it.key} · ${it.match} · block ${it.blockIndex ?: "none"}", style = MaterialTheme.typography.bodySmall) }
                        Text("Outline (${d.outline.size}):", style = MaterialTheme.typography.titleSmall)
                        d.outline.forEach { Text("• ${it.title}  (${it.kind}, block ${it.blockIndex})", style = MaterialTheme.typography.bodySmall) }
                        Text("Quiz questions: ${d.questions.size}")
                    }
                }
            }
        },
    )
}
