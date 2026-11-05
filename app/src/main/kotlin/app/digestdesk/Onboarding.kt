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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.digestdesk.core.data.DigestSchedule
import app.digestdesk.core.designsystem.DeskIcons
import app.digestdesk.core.data.Profile
import app.digestdesk.core.data.sync.DeviceCode
import app.digestdesk.core.data.sync.GitHubAccount
import app.digestdesk.core.data.sync.GitHubSignIn
import app.digestdesk.core.data.sync.RepoRef
import app.digestdesk.core.data.sync.SyncException
import app.digestdesk.core.designsystem.DeskTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.time.ZoneId

const val SETUP_DONE_PREF = "setup.done"
const val DIGEST_REPO_NAME = "digest-data"

/** Where the GitHub part of the setup is. */
sealed interface SignInState {
    data object Idle : SignInState
    data object Starting : SignInState
    data class ShowCode(val code: DeviceCode) : SignInState
    data class Preparing(val what: String) : SignInState
    data class Done(val repo: RepoRef) : SignInState
    data class Failed(val message: String) : SignInState
}

/**
 * The GitHub part of the first-run setup: sign in with a code (no password typed, no token made), then the
 * app makes the private repo and puts the digest's instructions in it.
 */
class SetupViewModel(private val app: DigestDeskApp) : ViewModel() {
    private val _signIn = MutableStateFlow<SignInState>(SignInState.Idle)
    val signIn: StateFlow<SignInState> = _signIn.asStateFlow()
    private var job: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    /** The token once GitHub gave it, so a failed repo step can be retried without signing in again. */
    private var token: String? = null

    /** The app is in front again (back from the browser): check with GitHub now. */
    fun onResume() { wake.trySend(Unit) }

    val canSignIn: Boolean get() = BuildConfig.GITHUB_CLIENT_ID.isNotBlank()

    fun startSignIn() {
        job?.cancel()
        job = viewModelScope.launch {
            try {
                val known = token
                if (known != null) {
                    prepare(known)
                    return@launch
                }
                _signIn.value = SignInState.Starting
                val flow = GitHubSignIn(BuildConfig.GITHUB_CLIENT_ID)
                val code = flow.start()
                _signIn.value = SignInState.ShowCode(code)
                val t = flow.awaitToken(code, wake)
                token = t
                prepare(t)
            } catch (e: SyncException) {
                _signIn.value = SignInState.Failed(e.message ?: "Something went wrong")
            } catch (_: Exception) {
                _signIn.value = SignInState.Failed("Something went wrong. Check the connection and try again.")
            }
        }
    }

    /** Makes (or finds) the private repo, connects sync, and writes the digest's instructions into it. */
    private suspend fun prepare(token: String) {
        _signIn.value = SignInState.Preparing("Making your private repository…")
        val (repo, hadDigest) = GitHubAccount(token).ensureRepo(DIGEST_REPO_NAME)
        val data = app.data.await()
        _signIn.value = SignInState.Preparing("Connecting…")
        data.sync.connect(repo.toString(), token)
        _signIn.value = SignInState.Preparing("Writing your digest's instructions…")
        val files = mutableMapOf("README.md" to readme(repo))
        if (!hadDigest) files["DIGEST.md"] = app.assets.open("setup/DIGEST.md").use { it.readBytes().toString(Charsets.UTF_8) }
        data.sync.seed(files)
        _signIn.value = SignInState.Done(repo)
        try { data.sync.sync() } catch (_: Exception) { /* the library shows sync problems */ }
    }

    fun reset() { job?.cancel(); token = null; _signIn.value = SignInState.Idle }

    suspend fun connectedRepo(): RepoRef? = app.data.await().sync.repoRef()

    private fun readme(repo: RepoRef) = """# My ML Paper Digest

This private repository holds my ML Paper Digest. A scheduled task in my Claude account writes each edition here
by following [DIGEST.md](DIGEST.md), and the Digest Desk app on my phone reads it.

- `editions/`, `feedback/`, `status/`: written by the digest.
- `user/`: written by the app (my saved papers, quiz answers, reading place, schedule changes, requests, profile).

Keep it private: it holds my profile and answers. Repository: $repo.
"""
}

private enum class Step { Welcome, GitHub, Role, Math, Research, Knows, Interests, Goals, Schedule, Claude }

private val ROLES = listOf("Undergraduate student", "Master's student", "PhD student", "Researcher", "ML engineer", "Data scientist", "Software engineer", "Something else")
private val MATH = listOf("Intuition first, light math", "Intuition, then the math", "Give me all the math")
private val KNOWS = listOf(
    "Linear algebra & probability", "Deep learning basics", "Transformers & attention", "CNNs & vision models", "Reinforcement learning",
    "Diffusion & generative models", "Optimization", "Statistical learning theory", "NLP", "Signal processing", "Classical ML",
)
private val GOALS = listOf("Stay current", "A map of the field: venues, labs, authors", "Keep sharp with quizzes", "Ideas for my research", "Tools for my work")
private val DAYS = listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun")

/**
 * First-run setup, one question at a time. Everything is a tap except two optional text boxes; the only
 * things done outside the app are approving GitHub and pasting one message into Claude.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupFlow(app: DigestDeskApp, desk: DeskViewModel, onFinish: () -> Unit, onUseToken: () -> Unit) {
    val setup: SetupViewModel = viewModel(factory = viewModelFactory { initializer { SetupViewModel(app) } })
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableStateOf(Step.Welcome) }
    var roles by rememberSaveable { mutableStateOf(listOf<String>()) }
    var roleText by rememberSaveable { mutableStateOf("") }
    var math by rememberSaveable { mutableStateOf(MATH[1]) }
    var research by rememberSaveable { mutableStateOf("") }
    var knows by rememberSaveable { mutableStateOf(listOf<String>()) }
    var knowsText by rememberSaveable { mutableStateOf("") }
    var goals by rememberSaveable { mutableStateOf(listOf(GOALS[0])) }
    var goalsText by rememberSaveable { mutableStateOf("") }
    var interests by remember { mutableStateOf(DEFAULT_INTERESTS) }
    var issueDays by rememberSaveable { mutableStateOf(listOf(4)) }
    var spotlightDays by rememberSaveable { mutableStateOf(listOf(1)) }
    var time by rememberSaveable { mutableStateOf(DigestSchedule.DEFAULT_TIME) }
    var repo by rememberSaveable { mutableStateOf<String?>(null) }
    var claudeAppDone by rememberSaveable { mutableStateOf(false) }
    var taskDone by rememberSaveable { mutableStateOf(false) }
    var firstRequested by rememberSaveable { mutableStateOf(false) }
    val signIn by setup.signIn.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { repo = setup.connectedRepo()?.toString() }
    // Connected another way (the token dialog): pick it up.
    val settings by desk.settings.collectAsStateWithLifecycle()
    LaunchedEffect(settings.sync?.repo) { settings.sync?.repo?.let { repo = it } }
    LaunchedEffect(signIn) { (signIn as? SignInState.Done)?.let { repo = it.repo.toString(); step = Step.Role } }

    val order = Step.entries
    fun next() { step = order[(order.indexOf(step) + 1).coerceAtMost(order.lastIndex)] }
    fun back() { step = order[(order.indexOf(step) - 1).coerceAtLeast(0)] }
    BackHandler(enabled = step != Step.Welcome) { back() }

    fun profile(): Profile {
        val about = buildString {
            append(roles.filter { it != "Something else" }.joinToString(", ").ifEmpty { "Interested in machine learning" })
            if (roleText.isNotBlank()) append(". ").append(roleText.trim())
            append(". Math: ").append(math.lowercase()).append(".")
        }
        return Profile(
            about = about,
            research = research.trim(),
            knows = (knows + listOfNotNull(knowsText.trim().ifEmpty { null })).joinToString(", "),
            wants = (goals + listOfNotNull(goalsText.trim().ifEmpty { null })).joinToString(". "),
            interests = interests,
            schedule = DigestSchedule.of(ZoneId.systemDefault().id, issueDays, spotlightDays, startFor(time)),
        )
    }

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
                            Text("ML PAPER DIGEST", style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.primary)
                            Text("Your own paper digest, written for you", style = DeskTheme.type.readingDisplay)
                            Muted("Twice a week your own Claude picks the most important machine-learning papers for you, explains them with intuition first, and ends with a short quiz. You read it here, offline too.")
                            Bullet("A Spotlight on one paper and a weekly Issue, on the days you choose")
                            Bullet("Tailored to what you study and what you already know")
                            Bullet("Private: everything lives on your phone and in your own private GitHub repository")
                            Muted("You need a Claude Pro or Max plan and a free GitHub account. Setup takes about 5 minutes.")
                        }
                        Step.GitHub -> GitHubStep(setup, signIn, repo, onUseToken = onUseToken, onSkip = { next() })
                        Step.Role -> {
                            Question("What best describes you?", "Pick any that fit.")
                            Chips(ROLES, roles) { roles = it }
                            OutlinedTextField(roleText, { roleText = it.take(300) }, label = { Text("Anything to add? (optional)") }, placeholder = { Text("Your field, lab or company") }, modifier = Modifier.fillMaxWidth())
                        }
                        Step.Math -> {
                            Question("How do you like the math?", "Every equation comes with plain words either way.")
                            Chips(MATH, listOf(math), single = true) { math = it.firstOrNull() ?: math }
                        }
                        Step.Research -> {
                            Question("What are you working on, or curious about?", "Optional. A sentence or two helps the digest connect papers to your work.")
                            OutlinedTextField(research, { research = it.take(2_000) }, modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                                placeholder = { Text("For example: why small transformers generalize; vision models for medical images; RL for robotics") })
                        }
                        Step.Knows -> {
                            Question("What do you already know well?", "So the digest doesn't explain what you know.")
                            Chips(KNOWS, knows) { knows = it }
                            OutlinedTextField(knowsText, { knowsText = it.take(500) }, label = { Text("Something else (optional)") }, modifier = Modifier.fillMaxWidth())
                        }
                        Step.Interests -> {
                            Question("How much do you want of each subject?", "1 is \"only the big news\", 5 is \"most weeks\". Landmark results always make it in.")
                            interests.forEachIndexed { i, it ->
                                InterestRow(it, onLevel = { lv -> interests = interests.toMutableList().also { l -> l[i] = it.copy(level = lv) } }, onRemove = { interests = interests.filterIndexed { k, _ -> k != i } })
                            }
                        }
                        Step.Goals -> {
                            Question("What do you want from it?", "Pick any.")
                            Chips(GOALS, goals) { goals = it }
                            OutlinedTextField(goalsText, { goalsText = it.take(500) }, label = { Text("Anything else? (optional)") }, modifier = Modifier.fillMaxWidth())
                        }
                        Step.Schedule -> {
                            Question("When should it arrive?", "Pick any days for each, or none. Times are in your time zone, ${ZoneId.systemDefault().id}. You can skip or delay any edition later.")
                            Label("The Issue (several papers)")
                            DayChips(issueDays) { issueDays = it }
                            Label("The Spotlight (one paper)")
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
                                copyText(context, "Digest setup for Claude", setupMessage(repo ?: "your/$DIGEST_REPO_NAME", profile().schedule))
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
                        if (repo != null) Button(onClick = { next() }) { Text("Next") }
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
                        }) { Text(if (step == Step.Research && research.isBlank()) "Skip" else "Next") }
                    }
                }
            }
        }
    }
}

@Composable
private fun GitHubStep(setup: SetupViewModel, state: SignInState, repo: String?, onUseToken: () -> Unit, onSkip: () -> Unit) {
    val context = LocalContext.current
    Question("Your private repository", "Your editions, answers and profile live in a private GitHub repository that only you and your digest can see. The app makes it for you.")
    when {
        repo != null && state !is SignInState.Preparing -> Done("Connected to $repo")
        !setup.canSignIn -> {
            Muted("Sign-in with a code isn't available in this build. Connect with a token instead; the app shows you exactly what to tap.")
            Button(onClick = onUseToken) { Text("Connect with a token") }
        }
        else -> when (state) {
            SignInState.Idle, is SignInState.Failed -> {
                if (state is SignInState.Failed) Text(state.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                Button(onClick = setup::startSignIn) { Text(if (state is SignInState.Failed) "Try again" else "Sign in with GitHub") }
                TextButton(onClick = { openWeb(context, "https://github.com/signup") }) { Text("No GitHub account? Make one (free)") }
            }
            SignInState.Starting -> Waiting("Asking GitHub for a code…")
            is SignInState.ShowCode -> {
                LaunchedEffect(state.code.userCode) { copyText(context, "GitHub code", state.code.userCode) }
                LifecycleResumeEffect(Unit) { setup.onResume(); onPauseOrDispose { } }
                Muted("1. Open GitHub. 2. Paste this code (it's copied). 3. Tap Authorize. Then come back here.")
                Text(
                    state.code.userCode, fontFamily = FontFamily.Monospace, fontSize = 34.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 8.dp),
                )
                Button(onClick = { openWeb(context, state.code.verificationUri) }) { Text("Open GitHub") }
                Waiting("Waiting for you to approve on GitHub…")
                TextButton(onClick = setup::reset) { Text("Start again") }
            }
            is SignInState.Preparing -> Waiting(state.what)
            is SignInState.Done -> Done("Connected to ${state.repo}")
        }
    }
    if (repo == null) TextButton(onClick = onSkip) { Text("Skip for now (you can connect later in Settings)") }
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
fun setupMessage(repo: String, schedule: DigestSchedule?): String = """Please create a scheduled task named "ML Paper Digest".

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
private fun Task(n: Int, done: Boolean, title: String, detail: String, action: String, onClick: () -> Unit, enabled: Boolean = true) {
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

@Composable
private fun Waiting(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Muted(text)
    }
}

@Composable
private fun Done(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(options: List<String>, selected: List<String>, single: Boolean = false, onChange: (List<String>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { o ->
            val on = o in selected
            FilterChip(
                selected = on,
                onClick = { onChange(if (single) listOf(o) else if (on) selected - o else selected + o) },
                label = { Text(o) },
                leadingIcon = if (on) ({ Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }) else null,
            )
        }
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
