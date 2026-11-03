package com.ofirpaz.digestdesk

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ofirpaz.digestdesk.core.designsystem.ThemeMode
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(vm: DeskViewModel, app: DigestDeskApp, onConnect: () -> Unit, onYourData: () -> Unit, modifier: Modifier = Modifier) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val theme by app.theme.collectAsState()
    var zotero by remember { mutableStateOf(false) }
    var fire by remember { mutableStateOf(false) }
    var profile by rememberSaveable { mutableStateOf(false) }
    if (profile) {
        ProfileScreen(vm, onBack = { profile = false }, modifier = modifier)
        return
    }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> vm.setNotifications(granted) }
    val context = LocalContext.current
    SettingsContent(
        s, theme,
        SettingsActions(
            syncNow = vm::syncNow, connect = onConnect, disconnect = { vm.disconnect() },
            notify = { on -> if (on && !Notifications.permitted(context)) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.setNotifications(on) },
            theme = vm::setTheme, zotero = { zotero = true }, fire = { fire = true }, yourData = onYourData, profile = { profile = true },
        ),
        modifier,
    )
    if (zotero) ZoteroDialog(vm, s.zoteroUser) { zotero = false }
    if (fire) FireDialog(vm, s.fireConfigured) { fire = false }
}

class SettingsActions(
    val syncNow: () -> Unit,
    val connect: () -> Unit,
    val disconnect: () -> Unit,
    val notify: (Boolean) -> Unit,
    val theme: (ThemeMode) -> Unit,
    val zotero: () -> Unit,
    val fire: () -> Unit,
    val yourData: () -> Unit,
    val profile: () -> Unit = {},
)

@Composable
fun SettingsContent(s: SettingsState, theme: ThemeMode, a: SettingsActions, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var friend by remember { mutableStateOf(false) }
    val sync = s.sync

    DeskList(title = "Settings", modifier = modifier) {
        item(key = "sync-label") { SectionLabel("Sync") }
        item(key = "sync") {
            DeskCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (sync?.connected == true) {
                        Text(sync.repo.orEmpty(), style = MaterialTheme.typography.titleMedium)
                        Muted(
                            buildString {
                                append(if (sync.running) "Syncing…" else "Updated ${ago(sync.lastSuccess)}")
                                if (sync.pending > 0) append(" · ${sync.pending} change${if (sync.pending > 1) "s" else ""} to send")
                            },
                        )
                        sync.lastError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = a.syncNow) { Text("Sync now") }
                            OutlinedButton(onClick = a.connect) { Text("Replace token") }
                        }
                        TextButton(onClick = a.disconnect) { Text("Disconnect") }
                    } else {
                        Text("Not connected", style = MaterialTheme.typography.titleMedium)
                        Muted("Connect the private GitHub repo your digest writes to. Editions then arrive by themselves, and your saves, answers and schedule changes reach the digest.")
                        Button(onClick = a.connect) { Text("Connect") }
                    }
                }
            }
        }
        item(key = "notify") {
            Toggle("New-edition notification", "One note when an edition arrives. Nothing else.", s.notifications, a.notify)
        }

        item(key = "look-label") { SectionLabel("Look") }
        item(key = "theme") { com.ofirpaz.digestdesk.core.designsystem.ThemeSwatches(theme, a.theme) }
        item(key = "look-note") { Muted("Text size, fonts and reading helpers are under Aa in the reader.") }

        item(key = "conn-label") { SectionLabel("Connections") }
        item(key = "zotero") {
            Row2(
                title = "Zotero",
                detail = s.zoteroUser?.let { "Connected · user $it. Saved papers can go to an \"ML Paper Digest\" collection." } ?: "Send saved papers to your Zotero library.",
                action = if (s.zoteroUser == null) "Set up" else "Change",
            ) { a.zotero() }
        }
        item(key = "fire") {
            Row2(
                title = "Start runs from the phone",
                detail = if (s.fireConfigured) "Connected. \"Get it now\" starts the digest right away." else "Optional. Lets \"Get it now\" start the digest at once instead of waiting for the next run.",
                action = if (s.fireConfigured) "Change" else "Set up",
            ) { a.fire() }
        }
        item(key = "links") {
            Row2(
                title = "Open edition links in the app",
                detail = "Links in digest emails can open here. Android asks you to allow it once: turn on the claude.ai link.",
                action = "Open",
            ) {
                context.startActivity(Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, "package:${context.packageName}".toUri()))
            }
        }

        item(key = "data-label") { SectionLabel("You") }
        item(key = "profile") {
            Row2("Profile & interests", "Who you are, your research, and how much you want of each subject (1 to 5). Your digest reads it.", "Edit", a.profile)
        }
        item(key = "data") {
            Row2("Export, import, delete", "A copy of everything personal, or a fresh start.", "Open", a.yourData)
        }
        item(key = "friend") {
            Row2("Set it up for a friend", "Each friend gets their own digest from their own Claude, and their own private data.", "How", ) { friend = true }
        }

        item(key = "about-label") { SectionLabel("About") }
        item(key = "about") {
            Muted("Digest Desk ${BuildConfig.VERSION_NAME}${if (BuildConfig.DEBUG) " (dev)" else ""} · fonts under the SIL Open Font License, MathJax under Apache 2.0.")
        }
    }

    if (friend) FriendDialog { friend = false }
}

@Composable
private fun Toggle(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Muted(detail)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Row2(title: String, detail: String, action: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Muted(detail)
        }
        OutlinedButton(onClick = onClick) { Text(action) }
    }
}

/** Connect (or reconnect) the data repo: three short steps, each with a button that does the work. */
@Composable
fun ConnectDialog(vm: DeskViewModel, current: String?, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var repo by remember { mutableStateOf(current ?: "") }
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDone() },
        title = { Text(if (current == null) "Connect your digest" else "Replace the token") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (current == null) {
                    Text("1. Your private repo", style = MaterialTheme.typography.titleSmall)
                    Muted("The digest writes editions there and reads your saves and answers. Skip this if you already have one.")
                    OutlinedButton(onClick = { openWeb(context, "https://github.com/new?name=digest-data&visibility=private&description=My+ML+Paper+Digest") }) { Text("Create it on GitHub") }
                    OutlinedTextField(repo, { repo = it; error = null }, label = { Text("owner/name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("2. A key for this phone", style = MaterialTheme.typography.titleSmall)
                }
                Muted("GitHub opens with everything filled in. Under Repository access pick \"Only select repositories\" and your repo, then Generate and copy the token.")
                OutlinedButton(onClick = {
                    openWeb(
                        context,
                        "https://github.com/settings/personal-access-tokens/new?name=Digest+Desk+phone" +
                            "&description=Lets+the+Digest+Desk+app+read+and+write+your+digest+repo&contents=write&expires_in=366",
                    )
                }) { Text("Create the token") }
                OutlinedTextField(
                    token, { token = it; error = null }, label = { Text("Paste the token") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Muted("It's stored only on this phone, encrypted, and used only to talk to GitHub.")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            Button(enabled = !busy && repo.isNotBlank() && token.isNotBlank(), onClick = {
                busy = true
                scope.launch {
                    error = vm.connect(repo, token)
                    busy = false
                    if (error == null) onDone()
                }
            }) { Text(if (busy) "Checking…" else "Connect") }
        },
        dismissButton = { TextButton(onClick = onDone, enabled = !busy) { Text("Cancel") } },
    )
}

@Composable
private fun ZoteroDialog(vm: DeskViewModel, current: String?, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf(current ?: "") }
    var key by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Zotero") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Muted("Create a key with library access and write access. Your user ID is shown on the same page.")
                OutlinedButton(onClick = { openWeb(context, "https://www.zotero.org/settings/keys/new") }) { Text("Get a key on zotero.org") }
                OutlinedTextField(user, { user = it; error = null }, label = { Text("User ID (a number)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(key, { key = it; error = null }, label = { Text("API key") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (current != null) TextButton(onClick = { vm.forgetZotero(); onDone() }) { Text("Disconnect Zotero") }
            }
        },
        confirmButton = {
            Button(enabled = !busy && user.isNotBlank() && key.isNotBlank(), onClick = {
                busy = true
                scope.launch { error = vm.saveZotero(user, key); busy = false; if (error == null) onDone() }
            }) { Text(if (busy) "Checking…" else "Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

@Composable
private fun FireDialog(vm: DeskViewModel, configured: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Start runs from the phone") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Muted("On claude.ai, open Scheduled tasks, pick your digest task, and add an API trigger. Copy its Fire URL and token here.")
                OutlinedButton(onClick = { openWeb(context, "https://claude.ai/code/routines") }) { Text("Open scheduled tasks") }
                OutlinedTextField(url, { url = it; error = null }, label = { Text("Fire URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(token, { token = it; error = null }, label = { Text("Token") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (configured) TextButton(onClick = { vm.forgetFire(); onDone() }) { Text("Remove") }
            }
        },
        confirmButton = {
            Button(enabled = url.isNotBlank() && token.isNotBlank(), onClick = { scope.launch { error = vm.saveFire(url, token); if (error == null) onDone() } }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

@Composable
private fun FriendDialog(onDone: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Set it up for a friend") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Muted("Nothing of yours is shared. Your friend:")
                Text("1. Installs this app and taps Connect. The app walks them through creating a private repo and a token.")
                Text("2. Pastes the setup message below into their own Claude. Claude creates their scheduled digest task, writing to their repo.")
                Text("3. Opens the app on Monday or Thursday morning.")
                OutlinedButton(onClick = { copyText(context, "Digest setup", FRIEND_PROMPT) }) { Text("Copy the setup message") }
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Done") } },
    )
}

private const val FRIEND_PROMPT = """Please set up a scheduled task for me that writes an "ML Paper Digest".

- Schedule: a Spotlight (one paper in depth plus a short multiple-choice quiz) every Monday and an Issue (two deep dives, quick takes and a quiz) every Thursday, both at 07:46 in my time zone.
- Output: commit each edition to my private GitHub repo OWNER/NAME (branch main), exactly as described in the Digest Desk data contract: https://github.com/ofir-paz/digest-desk/blob/main/docs/04-data-contract.md
- Before each run, read user/ in that repo: my saved papers, quiz answers, schedule changes (skips, delays, pause) and requests, and follow them as the contract says.
- Ask me what I research and what I already know, so the digest fits me.

Replace OWNER/NAME with my repo before starting."""
