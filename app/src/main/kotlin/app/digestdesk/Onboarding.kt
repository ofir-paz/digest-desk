package app.digestdesk

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.digestdesk.core.data.DigestSchedule
import app.digestdesk.core.data.Profile
import app.digestdesk.core.data.parseProfile
import app.digestdesk.core.designsystem.DeskIcons
import app.digestdesk.core.designsystem.DeskTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZoneId

const val SETUP_DONE_PREF = "setup.done"

private enum class Step { Welcome, GitHub, You, Schedule, Claude }

private val DAYS = listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun")

/**
 * First-run setup in five short screens. The only typing is none at all: GitHub pages open filled in, the
 * profile comes from an interview in Claude, and the schedule is taps.
 */
@Composable
fun SetupFlow(app: DigestDeskApp, desk: DeskViewModel, onFinish: () -> Unit) {
    val connect = connectViewModel(app)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(Step.Welcome) }
    var importedText by rememberSaveable { mutableStateOf<String?>(null) }
    val imported = remember(importedText) { importedText?.let(::parseProfile) }
    var interviewOpened by rememberSaveable { mutableStateOf(false) }
    var pasteFailed by rememberSaveable { mutableStateOf(false) }
    var pastingByHand by remember { mutableStateOf(false) }
    var issueDays by rememberSaveable { mutableStateOf(listOf(4)) }
    var spotlightDays by rememberSaveable { mutableStateOf(listOf(1)) }
    var time by rememberSaveable { mutableStateOf(DigestSchedule.DEFAULT_TIME) }
    var claudeAppDone by rememberSaveable { mutableStateOf(false) }
    var taskDone by rememberSaveable { mutableStateOf(false) }
    var firstRequested by rememberSaveable { mutableStateOf(false) }
    val settings by desk.settings.collectAsStateWithLifecycle()
    val existing by desk.profile.collectAsStateWithLifecycle()
    val repo = settings.sync?.repo
    val keyState by connect.state.collectAsStateWithLifecycle()
    // Connected: on to the next question by itself.
    LaunchedEffect(keyState) { if (keyState is KeyState.Done && step == Step.GitHub) step = Step.You }

    val order = Step.entries
    fun next() { step = order[(order.indexOf(step) + 1).coerceAtMost(order.lastIndex)] }
    fun back() { step = order[(order.indexOf(step) - 1).coerceAtLeast(0)] }
    BackHandler(enabled = step != Step.Welcome) { back() }

    /** The profile to keep: the one from the interview, else what's already there, with the chosen schedule. */
    fun profile(): Profile = (imported ?: existing?.takeIf { it.updatedAt != null } ?: Profile())
        .copy(schedule = DigestSchedule.of(ZoneId.systemDefault().id, issueDays, spotlightDays, startFor(time)))
    val nouns = Nouns.of(imported ?: existing)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().imePadding().fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (step != Step.Welcome) Progress(order.indexOf(step), order.size - 1)
            AnimatedContent(
                targetState = step,
                transitionSpec = { (slideInHorizontally { it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut()) },
                modifier = Modifier.weight(1f).widthIn(max = 640.dp),
                label = "setup",
            ) { s ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    when (s) {
                        Step.Welcome -> {
                            Spacer(Modifier.height(24.dp))
                            Text("DIGEST DESK", style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.primary)
                            Text("Your own digest, written for you", style = DeskTheme.type.readingDisplay)
                            Muted("On the days you choose, your own Claude finds what matters in the subjects you follow, explains it clearly, and can end with a short quiz. It started as a digest of machine-learning papers; it works as well for news, science, nature, politics or anything else. You read it here, offline too.")
                            Bullet("A Spotlight on one thing in depth, and an Issue with several")
                            Bullet("Tailored to what you know and what you want, from a short interview with Claude")
                            Bullet("Private: everything lives on your phone and in your own private GitHub repository")
                            Muted("You need a Claude Pro or Max plan and a free GitHub account. Setup takes about 10 minutes, most of it the interview.")
                        }
                        Step.GitHub -> {
                            Question("Your private repository", "Your editions, answers and profile live in a private GitHub repository that only you and your digest can see. This phone gets a key to that one repository and nothing else.")
                            if (repo != null && keyState !is KeyState.Working) DoneLine("Connected to $repo")
                            else {
                                KeySteps(connect)
                                TextButton(onClick = { context.let { openWeb(it, "https://github.com/signup") } }) { Text("No GitHub account? Make one (free)") }
                            }
                        }
                        Step.You -> {
                            Question("Tell Claude about you", "No forms: Claude interviews you in a chat about what you want to follow and how deep to go. Mostly taps, about 10 minutes.")
                            Task(
                                n = 1, done = interviewOpened, title = "Have the interview",
                                detail = "Claude opens with the first message ready: just send it. (It's also copied, in case the box is empty.)",
                                action = "Open Claude",
                            ) { openInterview(context, existing?.takeIf { it.updatedAt != null }); interviewOpened = true }
                            Task(
                                n = 2, done = imported != null, title = "Bring your profile back",
                                detail = "At the end Claude gives you one block of text. Tap its Copy button, come back here, and tap Paste.",
                                action = "Paste my profile",
                            ) {
                                val clip = clipboardText(context).orEmpty()
                                if (parseProfile(clip) != null) { importedText = clip; pasteFailed = false } else pasteFailed = true
                            }
                            if (pasteFailed) {
                                Text("The copied text isn't a profile yet. Copy the block Claude gave you at the end.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { pastingByHand = true }) { Text("Paste it by hand") }
                            }
                            imported?.let { ProfileSummary(it) }
                            if (imported == null) Muted("You can also skip this and fill in your profile later in Settings → Profile & interests.")
                        }
                        Step.Schedule -> {
                            Question("When should it arrive?", "Pick any days for each, or none. Times are in your time zone, ${ZoneId.systemDefault().id}. You can skip or delay any edition later.")
                            Label("The Issue (several ${nouns.many})")
                            DayChips(issueDays) { issueDays = it }
                            Label("The Spotlight (one ${nouns.one})")
                            DayChips(spotlightDays) { spotlightDays = it }
                            if (issueDays.isEmpty() && spotlightDays.isEmpty()) {
                                Muted("Nothing on a schedule: editions come only when you ask for one (Schedule → Get it now).")
                            }
                            Label("Arrives at")
                            ArrivalTime(time) { time = it }
                        }
                        Step.Claude -> ClaudeStep(
                            repo = repo,
                            schedule = profile().schedule,
                            claudeAppDone = claudeAppDone, onClaudeApp = {
                                openWeb(context, "https://github.com/apps/claude/installations/new"); claudeAppDone = true
                            },
                            taskDone = taskDone, onTask = {
                                val p = profile()
                                copyText(context, "Digest setup for Claude", setupMessage(repo ?: "your/$DIGEST_REPO_NAME", p.schedule, p.title))
                                openWeb(context, "https://claude.ai/code/routines"); taskDone = true
                            },
                            firstRequested = firstRequested, onFirst = { desk.requestNow("spotlight", "me", "My first edition"); firstRequested = true },
                        )
                    }
                }
            }
            // Bottom buttons, always in the same place.
            Row(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                when (step) {
                    Step.Welcome -> {
                        TextButton(onClick = { scope.launch { app.data.await().preferences.putString(SETUP_DONE_PREF, "true"); onFinish() } }) { Text("Look around first") }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { next() }) { Text("Set up my digest") }
                    }
                    Step.GitHub -> {
                        TextButton(onClick = { back() }) { Text("Back") }
                        Spacer(Modifier.weight(1f))
                        if (repo != null) Button(onClick = { next() }) { Text("Next") } else TextButton(onClick = { next() }) { Text("Skip for now") }
                    }
                    Step.Claude -> {
                        TextButton(onClick = { back() }) { Text("Back") }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = {
                            scope.launch { app.data.await().preferences.putString(SETUP_DONE_PREF, "true"); onFinish() }
                        }) { Text(if (taskDone) "Done" else "Finish later") }
                    }
                    else -> {
                        TextButton(onClick = { back() }) { Text("Back") }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = {
                            if (step == Step.Schedule) desk.saveProfile(profile())
                            next()
                        }) { Text(if (step == Step.You && imported == null) "Skip" else "Next") }
                    }
                }
            }
        }
    }
    if (pastingByHand) ImportDialog(onDismiss = { pastingByHand = false }) { text -> importedText = text; pasteFailed = false; pastingByHand = false }
}

@Composable
private fun ClaudeStep(
    repo: String?,
    schedule: DigestSchedule?,
    claudeAppDone: Boolean,
    onClaudeApp: () -> Unit,
    taskDone: Boolean,
    onTask: () -> Unit,
    firstRequested: Boolean,
    onFirst: () -> Unit,
) {
    Question("Last step: your digest in Claude", "Your own Claude writes the digest on a schedule. Two taps set it up.")
    Task(
        n = 1, done = claudeAppDone, title = "Let Claude write to your repository",
        detail = "On GitHub, install the Claude app and choose ${repo ?: "your digest repository"}. Skip this if you already gave Claude access to it.",
        action = "Open GitHub", onClick = onClaudeApp,
    )
    Task(
        n = 2, done = taskDone, title = "Create the scheduled task",
        detail = "The app copies a short message and opens Claude. There: New scheduled task → Create with Claude → paste → send. Claude sets up ${scheduleSummary(schedule)}.",
        action = "Copy and open Claude", onClick = onTask,
    )
    Task(
        n = 3, done = firstRequested, title = "Your first edition",
        detail = if (firstRequested) "Asked for. It usually arrives in 15 to 25 minutes. Pull down in the library to check." else "Once Claude has made the task, ask for a first Spotlight now instead of waiting for the schedule.",
        action = "Write my first edition", onClick = onFirst, enabled = taskDone && !firstRequested,
    )
}

/** The one message the person pastes into Claude to create their digest. */
fun setupMessage(repo: String, schedule: DigestSchedule?, title: String = ""): String = """Please create a scheduled task named "${title.ifBlank { Profile.DEFAULT_TITLE }}".

- Repository: $repo (branch main). It must push to main.
- Schedule: ${scheduleSummary(schedule)}.
- Also start it when an issue labeled "digest-now" is opened in that repository (GitHub trigger: issue opened, label digest-now).
- The task's instructions: "Read DIGEST.md in the repository and follow it exactly. Push to the main branch."
- It needs no connectors.

If Claude doesn't have access to the repository yet, tell me how to give it."""

internal fun scheduleSummary(s: DigestSchedule?): String {
    if (s == null) return "a Spotlight every Monday and an Issue every Thursday at ${DigestSchedule.DEFAULT_TIME}"
    val names = listOf("Mondays", "Tuesdays", "Wednesdays", "Thursdays", "Fridays", "Saturdays", "Sundays")
    fun days(d: List<Int>): String {
        val n = d.map { names[it - 1] }
        return if (n.size <= 1) n.joinToString() else n.dropLast(1).joinToString(", ") + " and " + n.last()
    }
    val parts = listOfNotNull(
        s.spotlightDays.takeIf { it.isNotEmpty() }?.let { "a Spotlight on ${days(it)}" },
        s.issueDays.takeIf { it.isNotEmpty() }?.let { "an Issue on ${days(it)}" },
    )
    if (parts.isEmpty()) return "no regular editions, only when asked for (time zone ${s.tz})"
    return parts.joinToString("; ") + ", starting at ${s.time} so it's ready by about ${arrivalFor(s.time)}, time zone ${s.tz}"
}

/** A run takes 15 to 25 minutes, so it starts this long before the chosen arrival time. */
private const val RUN_MINUTES = 20L

internal fun startFor(arrival: String): String =
    runCatching { java.time.LocalTime.parse(arrival).minusMinutes(RUN_MINUTES).toString() }.getOrDefault(arrival)

internal fun arrivalFor(start: String): String =
    runCatching { java.time.LocalTime.parse(start).plusMinutes(RUN_MINUTES).toString() }.getOrDefault(start)

@Composable
private fun Task(n: Int, done: Boolean, title: String, detail: String, action: String, enabled: Boolean = true, onClick: () -> Unit) {
    DeskCard(highlight = !done && enabled) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (done) Icon(Icons.Default.Check, contentDescription = "Done", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                else Text("$n", style = MaterialTheme.typography.labelLarge)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Muted(detail)
                if (done) TextButton(onClick = onClick, enabled = enabled) { Text("Again") }
                else Button(onClick = onClick, enabled = enabled) { Text(action) }
            }
        }
    }
}

@Composable
private fun Progress(at: Int, of: Int) {
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(of) { i ->
            Box(Modifier.height(4.dp).size(width = if (i + 1 == at) 22.dp else 10.dp, height = 4.dp).clip(CircleShape)
                .background(if (i + 1 <= at) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
        }
    }
}

@Composable
private fun Question(title: String, hint: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = DeskTheme.type.readingHeading)
        Muted(hint)
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))

@Composable
private fun Bullet(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayChips(days: List<Int>, onChange: (List<Int>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DAYS.forEach { (d, l) ->
            val on = d in days
            FilterChip(selected = on, onClick = { onChange(if (on) days - d else (days + d).sorted()) }, label = { Text(l) })
        }
    }
}

/** The arrival time as a button; tapping it opens a clock. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArrivalTime(time: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) {
        Icon(DeskIcons.Schedule, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(time, style = MaterialTheme.typography.titleLarge)
    }
    if (open) {
        val (h, m) = time.split(":").map { it.toIntOrNull() ?: 0 }.let { it[0] to it.getOrElse(1) { 0 } }
        val state = rememberTimePickerState(initialHour = h, initialMinute = m, is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current))
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { onChange("%02d:%02d".format(state.hour, state.minute)); open = false }) { Text("Set") } },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
            title = { Text("Arrival time") },
            text = { TimePicker(state) },
        )
    }
}

/** True when the app should open with the setup: nothing to read, not connected, and setup not finished or skipped. */
suspend fun needsSetup(app: DigestDeskApp): Boolean {
    val d = try { app.data.await() } catch (_: Exception) { return false }
    if (d.preferences.observeString(SETUP_DONE_PREF).first() == "true") return false
    return d.sync.repoRef() == null && d.editions.count().first() == 0
}
