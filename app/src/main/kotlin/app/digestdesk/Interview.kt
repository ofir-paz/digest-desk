package app.digestdesk

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.digestdesk.core.data.Profile
import app.digestdesk.core.designsystem.DeskTheme
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLEncoder

/*
 * The profile comes from an interview in Claude rather than from forms: the app opens a chat with a prepared
 * message, Claude asks questions (mostly taps), and ends with the profile as one JSON block that the app pastes.
 */

/** The message that starts the interview. With [current], Claude starts from that profile and asks only what's missing. */
fun interviewPrompt(current: Profile? = null): String = buildString {
    append(
        """You're helping me set up my personal digest: a reading briefing my own Claude writes for me on a schedule, which I read in the Digest Desk app. Get to know me through a friendly, thorough interview, then write my profile.

How to interview:
- One question at a time. Offer short tappable choices whenever you can (say when several may fit), and let me answer in my own words too.
- Start broad: what I want to follow. Often that's machine-learning research, but it can be anything: news, politics, science, nature, technology, business, health, sport, culture, a hobby, or a mix.
- Then go deep on each area I pick: its sub-topics, how much I want of each (1 = only the big news, 5 = most editions), what I already know well, and what I'm working on or curious about right now. Keep asking follow-ups until you could name the papers, stories or debates I'd care about.
- Also ask who I am (studies, work, background), how technical to be (math, jargon), how long and in what tone, sources I like or distrust, what I want from it (stay current, a map of the field with its people and places, ideas for my work, keeping sharp with a short quiz), whether I want a quiz, what must never be missed, and which topics win a tie.
- Expect 15 to 25 questions. Every few, sum up in one line what you've learned so I can correct you. Depth matters more than speed.

When you have the full picture (or I say I'm done), show a short summary and ask me to confirm. Then reply with only one JSON code block, in exactly this shape:

{"title": "a short name for my digest, like ML Paper Digest or Morning Brief",
 "focus": "papers" if it's mainly research papers, otherwise "general",
 "about": "who I am: studies, work, background, what I'm fluent in, how I like things explained",
 "research": "what I'm working on or exploring now, in detail (empty if nothing)",
 "knows": "what I already know well, so it isn't explained again",
 "wants": "what I want from the digest, what must never be missed, and the topics that win a tie",
 "sources": "sources I like, and ones to avoid",
 "style": "depth, math, length and tone",
 "quiz": true or false,
 "interests": [{"topic": "short subject name", "level": 1 to 5 in half steps, "detail": "the sub-topics it covers"}]}

Write the text fields in the first person, specific and detailed (names, methods, places, open questions), never generic. Give 5 to 15 interests, from most to least wanted.""",
    )
    if (current != null && (current.about.isNotBlank() || current.interests.isNotEmpty())) {
        append("\n\nThis is my current profile. Start from it: keep what's still right, ask about what's missing or may have changed, and give the full updated profile at the end.\n\n")
        append(profileJson(current))
    }
}

/** Opens a new Claude chat with the interview ready to send, and copies it too in case the message box comes up empty. */
fun openInterview(context: Context, current: Profile? = null) {
    val prompt = interviewPrompt(current)
    copyText(context, "Interview for Claude", prompt)
    openWeb(context, "https://claude.ai/new?q=" + URLEncoder.encode(prompt, "UTF-8").replace("+", "%20"))
}

/** A profile as the JSON Claude is asked to return (without the schedule, which the app keeps itself). */
internal fun profileJson(p: Profile): String = JsonObject(
    buildMap {
        if (p.title.isNotBlank()) put("title", JsonPrimitive(p.title))
        put("focus", JsonPrimitive(if (p.papers) Profile.FOCUS_PAPERS else Profile.FOCUS_GENERAL))
        put("about", JsonPrimitive(p.about)); put("research", JsonPrimitive(p.research))
        put("knows", JsonPrimitive(p.knows)); put("wants", JsonPrimitive(p.wants))
        put("sources", JsonPrimitive(p.sources)); put("style", JsonPrimitive(p.style)); put("quiz", JsonPrimitive(p.quiz))
        put("interests", JsonArray(p.interests.map { JsonObject(mapOf("topic" to JsonPrimitive(it.topic), "level" to JsonPrimitive(it.level), "detail" to JsonPrimitive(it.detail))) }))
    },
).toString()

/** A short look at a profile before using it: its name, what it's about and the top subjects. */
@Composable
fun ProfileSummary(p: Profile) {
    DeskCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(p.title.ifBlank { Profile.DEFAULT_TITLE }.uppercase(), style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.primary)
            if (p.about.isNotBlank()) Text(p.about, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
            p.interests.sortedByDescending { it.level }.take(6).forEach { i ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(i.topic, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface)
                    Tag(if (i.level % 1.0 == 0.0) i.level.toInt().toString() else i.level.toString())
                }
            }
            val more = p.interests.size - 6
            Muted(
                listOfNotNull(
                    if (more > 0) "and $more more subjects" else null,
                    if (p.papers) "research papers" else "articles and news",
                    if (p.quiz) "with a quiz" else "no quiz",
                ).joinToString(" · "),
            )
        }
    }
}
