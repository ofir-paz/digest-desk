package app.digestdesk

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.digestdesk.core.designsystem.MonthHeader
import app.digestdesk.core.model.LibraryGrouping
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.digestdesk.core.designsystem.DeskFonts
import app.digestdesk.core.designsystem.DeskTheme

/** Open quizzes first, then a history with scores and the concepts that keep tripping you up. */
@Composable
fun QuizzesScreen(vm: DeskViewModel, onOpenQuiz: (editionId: String) -> Unit, modifier: Modifier = Modifier) {
    val rows by vm.quizzes.collectAsStateWithLifecycle()
    QuizzesContent(rows, onOpenQuiz, modifier)
}

@Composable
fun QuizzesContent(rows: List<QuizRow>, onOpenQuiz: (editionId: String) -> Unit, modifier: Modifier = Modifier) {
    val open = rows.filter { it.open }
    val done = rows.filter { !it.open }
    val weak = rows.flatMap { (it.state?.wrongConcepts.orEmpty() + it.feedback?.wrongConcepts.orEmpty()).distinct() }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }

    val scored = done.mapNotNull { r ->
        val s = r.feedback?.score ?: r.state?.score
        val t = r.feedback?.total ?: r.state?.total
        if (s != null && t != null && t > 0) s to t else null
    }
    val subtitle = when {
        rows.isEmpty() -> null
        scored.isEmpty() -> "${open.size} open"
        else -> "${open.size} open · ${scored.sumOf { it.first }} of ${scored.sumOf { it.second }} points so far"
    }

    var toggled by rememberSaveable { mutableStateOf(setOf<String>()) }

    DeskList(title = "Quizzes", subtitle = subtitle, modifier = modifier) {
        if (rows.isEmpty()) {
            item(key = "empty") {
                Column(Modifier.padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("No quizzes yet", style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.onBackground)
                    Muted("Each edition ends with a short quiz. They collect here.")
                }
            }
        }
        if (open.isNotEmpty()) {
            item(key = "open-label") { SectionLabel("To answer") }
            items(open, key = { "o-" + it.edition.quizId }) { QuizCard(it, highlight = true) { onOpenQuiz(it.edition.edition.id) } }
        }
        if (done.isNotEmpty()) {
            item(key = "done-label") { SectionLabel("History") }
            // By month, like the library: the two newest months open, older ones folded into one line each.
            quizMonths(done).forEachIndexed { index, (key, list) ->
                val open = key in toggled != (index < 2)
                item(key = "m-$key") {
                    MonthHeader(LibraryGrouping.monthTitle(key), if (list.size == 1) "1 quiz" else "${list.size} quizzes", open, collapsible = true) {
                        toggled = if (key in toggled) toggled - key else toggled + key
                    }
                }
                if (open) items(list, key = { "d-" + it.edition.quizId }) { QuizCard(it, highlight = false) { onOpenQuiz(it.edition.edition.id) } }
            }
        }
        if (weak.isNotEmpty()) {
            item(key = "weak-label") { SectionLabel("Worth another look") }
            item(key = "weak") {
                DeskCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Muted("Concepts from questions you missed. Your digest uses these too.")
                        weak.take(12).forEach { (concept, n) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(concept, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                if (n > 1) Tag("×$n")
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Quizzes grouped by the month of their edition, newest first. */
internal fun quizMonths(rows: List<QuizRow>): List<Pair<String, List<QuizRow>>> =
    rows.sortedByDescending { it.edition.edition.date }.groupBy { it.edition.edition.date.take(7) }.toList()

@Composable
private fun QuizCard(row: QuizRow, highlight: Boolean, onClick: () -> Unit) {
    val e = row.edition
    DeskCard(Modifier.clickable(role = Role.Button, onClickLabel = "Open the quiz", onClick = onClick), highlight = highlight) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(editionKicker(e.edition.kind, e.edition.n, e.edition.date), style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Tag(row.label.text, strong = !row.label.done)
            }
            Text(e.title, style = MaterialTheme.typography.titleMedium.copy(fontFamily = DeskFonts.ReadingText), maxLines = 2, overflow = TextOverflow.Ellipsis)
            val kind = if (e.type == "mcq") "${row.total} multiple-choice questions" else "${e.count} written questions"
            Muted(
                when {
                    row.feedback?.summary?.isNotBlank() == true -> row.feedback.summary
                    e.type == "open" && row.state?.done == true && row.feedback == null -> "$kind · sent, feedback comes with the next digest run"
                    else -> kind
                },
            )
        }
    }
}
