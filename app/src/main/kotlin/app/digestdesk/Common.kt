package app.digestdesk

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.digestdesk.core.designsystem.DeskTheme
import app.digestdesk.core.model.LibraryGrouping

/** A list screen laid out like the library: centred, at most 720 dp wide, with the big serif title on top. */
@Composable
fun DeskList(
    title: String,
    modifier: Modifier = Modifier,
    kicker: String = LocalNouns.current.digest.uppercase(),
    subtitle: String? = null,
    actions: @Composable () -> Unit = {},
    bottomPadding: Int = 32,
    content: LazyListScope.() -> Unit,
) {
    // Text without its own colour must follow the theme; there is no Surface here to set it.
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 720.dp).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "title") {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).padding(top = 12.dp)) {
                        Text(kicker, style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(title, style = DeskTheme.type.readingDisplay, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.semantics { heading() })
                        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    }
                    actions()
                }
            }
            content()
        }
    }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text.uppercase(), style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
fun DeskCard(modifier: Modifier = Modifier, highlight: Boolean = false, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (highlight) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = content,
    )
}

/** A small label with a word, never colour alone. */
@Composable
fun Tag(text: String, strong: Boolean = false, color: Color? = null) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (strong) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = color ?: if (strong) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            // The label fonts have no check mark glyph, so "✓ " at the start becomes an icon.
            if (text.startsWith("✓ ")) Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp).padding(end = 2.dp))
            Text(text.removePrefix("✓ "), style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

fun editionLabel(kind: String, n: Int): String = "${if (kind == "spotlight") "Spotlight" else "Issue"} $n"

fun editionKicker(kind: String, n: Int, date: String): String =
    "${editionLabel(kind, n).uppercase()} · ${runCatching { LibraryGrouping.dayLabel(date) }.getOrDefault(date)}"

fun openWeb(context: Context, url: String) {
    try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, url.toUri())
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No browser found", Toast.LENGTH_SHORT).show()
    }
}

fun copyText(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    if (android.os.Build.VERSION.SDK_INT < 33) Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}

/** The text on the clipboard, or null. Android shows a small "pasted" note; call it only when the person tapped Paste. */
fun clipboardText(context: Context): String? = try {
    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
} catch (_: Exception) {
    null
}

/** What the digest's items are called: papers for a research digest (the default), articles for anything else. */
data class Nouns(val one: String, val many: String, val tab: String, val digest: String = app.digestdesk.core.data.Profile.DEFAULT_TITLE) {
    companion object {
        val Papers = Nouns("paper", "papers", "Papers")
        val Articles = Nouns("article", "articles", "Saved")
        fun of(p: app.digestdesk.core.data.Profile?): Nouns =
            (if (p == null || p.papers) Papers else Articles).copy(digest = p?.title?.ifBlank { null } ?: app.digestdesk.core.data.Profile.DEFAULT_TITLE)
    }
}

val LocalNouns = androidx.compose.runtime.compositionLocalOf { Nouns.Papers }

fun ago(millis: Long?, now: Long = System.currentTimeMillis()): String {
    if (millis == null) return "never"
    val m = (now - millis) / 60_000
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 60 * 24 -> "${m / 60} h ago"
        else -> "${m / (60 * 24)} days ago"
    }
}
