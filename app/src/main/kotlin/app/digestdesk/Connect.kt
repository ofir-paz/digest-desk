package app.digestdesk

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.digestdesk.core.data.sync.GitHubAccount
import app.digestdesk.core.data.sync.RepoRef
import app.digestdesk.core.data.sync.SyncException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

const val DIGEST_REPO_NAME = "digest-data"

/** GitHub's new-repository page with the name and "Private" already chosen. */
const val NEW_REPO_URL = "https://github.com/new?name=$DIGEST_REPO_NAME&visibility=private&description=My+private+digest%2C+read+in+the+Digest+Desk+app"

/**
 * GitHub's page for a fine-grained key, filled in: read and write files, open issues (how Get it now starts the
 * digest), and no expiry. The person picks the one repository it may touch; GitHub can't pre-fill that.
 */
const val NEW_KEY_URL = "https://github.com/settings/personal-access-tokens/new?name=Digest+Desk" +
    "&description=Lets+the+Digest+Desk+app+read+and+write+my+digest+repository&contents=write&issues=write&expires_in=none"

/** Where connecting the private repository is. */
sealed interface KeyState {
    data object Idle : KeyState
    data class Working(val what: String) : KeyState
    /** The key reaches several private repositories and none is called digest-data: the person picks one. */
    data class Choose(val repos: List<RepoRef>) : KeyState
    data class Done(val repo: RepoRef) : KeyState
    data class Failed(val message: String) : KeyState
}

/**
 * Connects the private repository with a key made for that repository alone, then puts the digest's
 * instructions in it. A ViewModel, so folding or unfolding the phone half way doesn't stop it.
 */
class ConnectViewModel(private val app: DigestDeskApp) : ViewModel() {
    private val _state = MutableStateFlow<KeyState>(KeyState.Idle)
    val state: StateFlow<KeyState> = _state.asStateFlow()
    /** Held in memory only while the person picks a repository. */
    private var key: String? = null

    fun connect(token: String) {
        key = token.trim()
        run(null)
    }

    fun choose(repo: RepoRef) = run(repo)

    fun reset() { key = null; _state.value = KeyState.Idle }

    private fun run(chosen: RepoRef?) {
        val t = key ?: return
        viewModelScope.launch {
            try {
                _state.value = KeyState.Working("Checking the key…")
                val ref = chosen ?: run {
                    val repos = try {
                        GitHubAccount(t).privateRepos(DIGEST_REPO_NAME)
                    } catch (e: SyncException) {
                        throw if (e.kind == SyncException.Kind.Auth) SyncException("GitHub didn't accept that key. Copy it again: it starts with github_pat_.", e.kind) else e
                    }
                    when {
                        repos.isEmpty() -> throw SyncException(
                            "This key can't see a private repository. Make it again and, under Repository access, choose \"Only select repositories\" and your digest's repository.",
                            SyncException.Kind.NotFound,
                        )
                        repos.size == 1 || repos.first().name.equals(DIGEST_REPO_NAME, ignoreCase = true) -> repos.first()
                        else -> { _state.value = KeyState.Choose(repos.take(12)); return@launch }
                    }
                }
                val data = app.data.await()
                _state.value = KeyState.Working("Connecting to $ref…")
                data.sync.connect(ref.toString(), t)
                _state.value = KeyState.Working("Writing your digest's instructions…")
                // Files already there (an adapted DIGEST.md, your own README) are kept.
                data.sync.seed(mapOf("README.md" to readme(ref), "DIGEST.md" to app.assets.open("setup/DIGEST.md").use { it.readBytes().toString(Charsets.UTF_8) }))
                key = null
                _state.value = KeyState.Done(ref)
                try { data.sync.sync() } catch (_: Exception) { /* the library shows sync problems */ }
            } catch (e: SyncException) {
                _state.value = KeyState.Failed(e.message ?: "Something went wrong")
            } catch (_: Exception) {
                _state.value = KeyState.Failed("Something went wrong. Check the connection and try again.")
            }
        }
    }

    private fun readme(repo: RepoRef) = """# My digest

This private repository holds my personal digest. A scheduled task in my Claude account writes each edition here
by following [DIGEST.md](DIGEST.md), and the Digest Desk app on my phone reads it.

- `editions/`, `feedback/`, `status/`: written by the digest.
- `user/`: written by the app (what I saved, quiz answers, reading place, schedule changes, requests, profile).

Keep it private: it holds my profile and answers. Repository: $repo.
"""
}

@Composable
fun connectViewModel(app: DigestDeskApp): ConnectViewModel = viewModel(factory = viewModelFactory { initializer { ConnectViewModel(app) } })

/**
 * The three steps to connect: make the repository, make a key for it alone, paste the key. Each step has a button
 * that opens exactly the right GitHub page. [makeRepo] is false when replacing the key of a connected repository.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeySteps(vm: ConnectViewModel, makeRepo: Boolean = true) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    var repoOpened by rememberSaveable { mutableStateOf(false) }
    var keyOpened by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    var pasteNote by rememberSaveable { mutableStateOf<String?>(null) }
    val busy = state is KeyState.Working
    var n = 1

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (makeRepo) {
            Step(
                n = n++, done = repoOpened, title = "Make your private repository",
                detail = "GitHub opens with the name and \"Private\" already chosen: tap Create repository. Skip this if you already have one.",
                action = "Open GitHub",
            ) { openWeb(context, NEW_REPO_URL); repoOpened = true }
        }
        Step(
            n = n++, done = keyOpened, title = "Make a key for that repository only",
            detail = "GitHub opens with the permissions filled in. Under Repository access choose \"Only select repositories\" and pick $DIGEST_REPO_NAME. Then tap Generate token, and Copy.",
            action = "Open GitHub",
        ) { openWeb(context, NEW_KEY_URL); keyOpened = true }
        Step(n = n, done = state is KeyState.Done, title = "Paste the key here", detail = "It stays on this phone, encrypted, and can open only that one repository.", action = null) {}

        when (val s = state) {
            is KeyState.Done -> DoneLine("Connected to ${s.repo}")
            is KeyState.Working -> WaitingLine(s.what)
            is KeyState.Choose -> {
                Muted("This key opens several private repositories. Which one is your digest's?")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    s.repos.forEach { r -> OutlinedButton(onClick = { vm.choose(r) }) { Text(r.name) } }
                }
            }
            else -> {
                Button(enabled = !busy, onClick = {
                    val clip = clipboardText(context)?.trim().orEmpty()
                    if (looksLikeKey(clip)) { pasteNote = null; vm.connect(clip) }
                    else pasteNote = "The copied text isn't a GitHub key. Copy the token on GitHub (it starts with github_pat_), or type it below."
                }) { Text("Paste the key and connect") }
                pasteNote?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                (s as? KeyState.Failed)?.let { Text(it.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                OutlinedTextField(
                    typed, { typed = it.trim() }, label = { Text("Or type the key") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = { if (typed.length >= 20) TextButton(onClick = { vm.connect(typed) }) { Text("Connect") } },
                )
            }
        }
    }
}

private fun looksLikeKey(s: String) = s.length >= 20 && s.none { it.isWhitespace() } && (s.startsWith("github_pat_") || s.startsWith("ghp_") || s.startsWith("gho_"))

@Composable
private fun Step(n: Int, done: Boolean, title: String, detail: String, action: String?, onClick: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Default.Check, contentDescription = "Done", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
            else Text("$n", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Muted(detail)
            if (action != null) {
                if (done) TextButton(onClick = onClick) { Text("Open again") } else OutlinedButton(onClick = onClick) { Text(action) }
            }
        }
    }
}

@Composable
internal fun WaitingLine(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Muted(text)
    }
}

@Composable
internal fun DoneLine(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Connect (or give a new key to) the data repository from Settings. */
@Composable
fun ConnectDialog(app: DigestDeskApp, current: String?, onDone: () -> Unit) {
    val vm = connectViewModel(app)
    val state by vm.state.collectAsStateWithLifecycle()
    // A fresh start each time the dialog opens, but not when folding the phone recreates it.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!opened) { vm.reset(); opened = true } }
    LaunchedEffect(state) { if (state is KeyState.Done) onDone() }
    AlertDialog(
        onDismissRequest = { if (state !is KeyState.Working) onDone() },
        title = { Text(if (current == null) "Connect your digest" else "A new key for $current") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { KeySteps(vm, makeRepo = current == null) } },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDone, enabled = state !is KeyState.Working) { Text("Cancel") } },
    )
}
