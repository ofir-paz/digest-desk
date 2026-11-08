package app.digestdesk

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.digestdesk.core.designsystem.ThemeMode
import kotlinx.coroutines.launch
import app.digestdesk.core.designsystem.ThemeSwatches

@Composable
fun SettingsScreen(vm: DeskViewModel, app: DigestDeskApp, onConnect: () -> Unit, onYourData: () -> Unit, onSetup: () -> Unit = {}, modifier: Modifier = Modifier) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val theme by app.theme.collectAsState()
    var zotero by remember { mutableStateOf(false) }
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
            theme = vm::setTheme, zotero = { zotero = true }, yourData = onYourData, profile = { profile = true }, setup = onSetup,
        ),
        modifier,
    )
    if (zotero) ZoteroDialog(vm, s.zoteroUser) { zotero = false }
}

class SettingsActions(
    val syncNow: () -> Unit,
    val connect: () -> Unit,
    val disconnect: () -> Unit,
    val notify: (Boolean) -> Unit,
    val theme: (ThemeMode) -> Unit,
    val zotero: () -> Unit,
    val yourData: () -> Unit,
    val profile: () -> Unit = {},
    val setup: () -> Unit = {},
)

@Composable
fun SettingsContent(s: SettingsState, theme: ThemeMode, a: SettingsActions, modifier: Modifier = Modifier) {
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
                            OutlinedButton(onClick = a.connect) { Text("New key") }
                        }
                        TextButton(onClick = a.disconnect) { Text("Disconnect") }
                    } else {
                        Text("Not connected", style = MaterialTheme.typography.titleMedium)
                        Muted("Connect the private GitHub repository your digest writes to, with a key for that repository only. Editions then arrive by themselves, and your saves, answers and schedule changes reach the digest.")
                        Button(onClick = a.connect) { Text("Connect") }
                    }
                }
            }
        }
        item(key = "notify") {
            Toggle("New-edition notification", "One note when an edition arrives. Nothing else.", s.notifications, a.notify)
        }

        item(key = "look-label") { SectionLabel("Look") }
        item(key = "theme") { ThemeSwatches(theme, a.theme) }
        item(key = "look-note") { Muted("Text size, fonts and reading helpers are under Aa in the reader.") }

        item(key = "conn-label") { SectionLabel("Connections") }
        item(key = "zotero") {
            Row2(
                title = "Zotero",
                detail = s.zoteroUser?.let { "Connected · user $it. Saved items can go to an \"ML Paper Digest\" collection." } ?: "Send what you saved to your Zotero library.",
                action = if (s.zoteroUser == null) "Set up" else "Change",
            ) { a.zotero() }
        }

        item(key = "data-label") { SectionLabel("You") }
        item(key = "profile") {
            Row2("Profile & interests", "Who you are, what you follow and how much of each (1 to 5). Claude can interview you to fill it in. Your digest reads it.", "Edit", a.profile)
        }
        item(key = "data") {
            Row2("Export, import, delete", "A copy of everything personal, or a fresh start.", "Open", a.yourData)
        }
        item(key = "friend") {
            Row2("Set up a digest", "The guided setup: your private repository, an interview with Claude about you, and your digest in Claude. Also for setting it up on a friend's phone.", "Start", a.setup)
        }

        item(key = "about-label") { SectionLabel("About") }
        item(key = "about") {
            Muted("Digest Desk ${BuildConfig.VERSION_NAME}${if (BuildConfig.DEBUG) " (dev)" else ""} · fonts under the SIL Open Font License, MathJax under Apache 2.0.")
        }
    }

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
