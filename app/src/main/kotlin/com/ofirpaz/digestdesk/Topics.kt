package com.ofirpaz.digestdesk

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ofirpaz.digestdesk.core.data.PaperInEdition
import com.ofirpaz.digestdesk.core.designsystem.DeskFonts
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme

/** What the digest has covered, as words sized by how often they come up. */
data class Topics(val words: List<Pair<String, Int>>, val editions: Int, val papers: Int, val saved: Int)

object TopicMaker {
    private val stop = setOf(
        "with", "from", "that", "this", "their", "into", "over", "under", "when", "what", "which", "your", "about", "more", "than",
        "learning", "models", "model", "neural", "networks", "network", "deep", "using", "towards", "toward", "large", "via", "through",
        "does", "make", "makes", "made", "they", "them", "these", "those", "data", "paper", "approach", "method", "methods", "based",
        "study", "beyond", "between", "without", "where", "while", "after", "before", "each", "only", "also", "issue", "spotlight",
        "trained", "training", "train", "used", "uses", "results", "result", "long", "simple", "learn", "learns", "show", "shows", "works", "work", "new", "really", "think", "know", "why", "how", "same", "every", "real", "small", "big", "good", "many", "much", "most", "some", "other", "first", "best", "case", "cases", "efficient",
    )

    /** Fields of study count most; frequent words from paper and edition titles fill in around them. */
    fun make(papers: List<PaperInEdition>, editions: Int, saved: Int): Topics {
        val weights = linkedMapOf<String, Int>()
        val labels = mutableMapOf<String, String>()
        fun add(label: String, w: Int) {
            val k = label.lowercase()
            weights[k] = (weights[k] ?: 0) + w
            labels.putIfAbsent(k, label)
        }
        papers.distinctBy { it.paper.key }.forEach { p ->
            p.paper.paper.field.split('&', ',', '/').map { it.trim() }.filter { it.length > 2 }.forEach { add(it.replaceFirstChar(Char::uppercase), 3) }
        }
        val titles = papers.distinctBy { it.paper.key }.map { it.paper.paper.title } + papers.map { it.editionTitle }.distinct()
        val counts = mutableMapOf<String, Int>()
        titles.forEach { t ->
            Regex("[A-Za-z][A-Za-z-]{3,}").findAll(t).map { it.value }.filter { it.lowercase() !in stop }.distinctBy { it.lowercase() }.forEach { w ->
                counts[w.lowercase()] = (counts[w.lowercase()] ?: 0) + 1
                labels.putIfAbsent(w.lowercase(), if (w.all { it.isUpperCase() || it == '-' }) w else w.lowercase())
            }
        }
        counts.filter { it.value >= 2 }.forEach { (k, n) -> weights[k] = (weights[k] ?: 0) + n }
        val top = weights.entries.sortedByDescending { it.value }.take(30).map { labels.getValue(it.key) to it.value }
        // Shuffle deterministically so big words don't all bunch at the start.
        return Topics(top.sortedBy { it.first.hashCode() }, editions, papers.distinctBy { it.paper.key }.size, saved)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopicCloud(topics: Topics, compact: Boolean, onTopic: (String) -> Unit, modifier: Modifier = Modifier) {
    val max = topics.words.maxOfOrNull { it.second } ?: 1
    val min = topics.words.minOfOrNull { it.second } ?: 1
    val shown = if (compact) topics.words.sortedByDescending { it.second }.take(16).sortedBy { it.first.hashCode() } else topics.words
    DeskCard(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("TOPICS IN YOUR DIGEST", style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                shown.forEachIndexed { i, (word, w) ->
                    val t = if (max == min) 0.5f else (w - min).toFloat() / (max - min)
                    Text(
                        word,
                        fontFamily = DeskFonts.ReadingText,
                        fontSize = (14 + t * (if (compact) 10 else 14)).sp,
                        fontWeight = if (t > 0.6f) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (i % 3 == 0 || t > 0.6f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClickLabel = "Search for $word") { onTopic(word) }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
            Text(
                "${topics.editions} editions · ${topics.papers} papers · ${topics.saved} saved · tap a topic to search",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
