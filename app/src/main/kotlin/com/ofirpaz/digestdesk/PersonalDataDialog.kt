package com.ofirpaz.digestdesk

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ofirpaz.digestdesk.core.data.personal.BadExportException
import com.ofirpaz.digestdesk.core.data.personal.ImportPreview
import com.ofirpaz.digestdesk.core.data.personal.PersonalData
import com.ofirpaz.digestdesk.core.data.personal.PersonalDataCodec
import com.ofirpaz.digestdesk.core.data.personal.PersonalSnapshot
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.core.security.PassphraseCrypto
import com.ofirpaz.digestdesk.core.security.WrongPassphraseException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

private const val MAX_IMPORT_BYTES = 20 * 1024 * 1024

/**
 * "Your data": edit the profile, export a copy, import one (with a preview first), or delete everything.
 * Everything here is stored encrypted on the phone; an export file is a copy you control.
 */
@Composable
fun PersonalDataDialog(app: DigestDeskApp, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var profile by remember { mutableStateOf("") }
    var profileLoaded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var exportPassphrase by remember { mutableStateOf("") }
    var pendingImport by remember { mutableStateOf<Pair<PersonalSnapshot, ImportPreview>?>(null) }
    var needPassphraseFor by remember { mutableStateOf<ByteArray?>(null) }
    var importPassphrase by remember { mutableStateOf("") }
    var confirmWipe by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        profile = try { app.data.await().preferences.observeString(PersonalData.PROFILE_KEY).first().orEmpty() } catch (_: Exception) { "" }
        profileLoaded = true
    }

    fun failure(e: Exception): String = when (e) {
        is WrongPassphraseException -> "Wrong passphrase, or the file is damaged"
        is BadExportException -> e.message ?: "That file isn't a Digest Desk export"
        else -> "That didn't work (${e::class.simpleName})"
    }

    suspend fun open(bytes: ByteArray, passphrase: CharArray?) {
        val plain = if (PassphraseCrypto.isEncrypted(bytes)) {
            if (passphrase == null) { needPassphraseFor = bytes; return }
            withContext(Dispatchers.Default) { PassphraseCrypto.decrypt(bytes, passphrase) }
        } else bytes
        val snapshot = PersonalDataCodec.fromZip(plain)
        pendingImport = snapshot to PersonalData(app.data.await()).preview(snapshot)
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = try {
                val bytes = withContext(Dispatchers.IO) {
                    PersonalData(app.data.await()).export(Instant.now().toString(), exportPassphrase.toCharArray().takeIf { it.isNotEmpty() })
                }
                withContext(Dispatchers.IO) { app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("no stream") }
                if (exportPassphrase.isNotEmpty()) "Exported, locked with your passphrase" else "Exported (not locked: anyone with the file can read it)"
            } catch (e: Exception) {
                failure(e)
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            message = try {
                val bytes = withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { readAtMost(it, MAX_IMPORT_BYTES + 1) } ?: error("no stream")
                }
                if (bytes.size > MAX_IMPORT_BYTES) "That file is too large to be an export" else { open(bytes, null); null }
            } catch (e: Exception) {
                failure(e)
            }
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text("PRIVATE", style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Your data", style = DeskTheme.type.readingDisplay, color = MaterialTheme.colorScheme.onBackground)
                Text(
                    "Everything personal lives on this phone, encrypted: your reading place, preferences and what you write below. Nothing is sent anywhere.",
                    style = DeskTheme.type.readingBody, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Section("About you")
                Text("A few lines about your background and interests. It stays here, and will help personalize your digest later.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = profile, onValueChange = { profile = it.take(PersonalData.MAX_PROFILE_CHARS) },
                    modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 10, enabled = profileLoaded,
                    label = { Text("Your profile") },
                    supportingText = { Text("${profile.length} / ${PersonalData.MAX_PROFILE_CHARS}") },
                )
                Button(onClick = {
                    scope.launch {
                        message = try { app.data.await().preferences.putString(PersonalData.PROFILE_KEY, profile); "Saved" } catch (e: Exception) { failure(e) }
                    }
                }, enabled = profileLoaded) { Text("Save profile") }

                Section("Export")
                Text("Make a copy of your reading state, preferences and profile. Lock it with a passphrase if it will leave your control; leave the box empty for a plain file.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = exportPassphrase, onValueChange = { exportPassphrase = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Passphrase (optional)") }, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = { Text("There is no way to recover a lost passphrase.") },
                )
                OutlinedButton(onClick = { exporter.launch("digest-desk-${Instant.now().toString().take(10)}.zip") }) { Text("Export…") }

                Section("Import")
                Text("Bring back a copy you exported. You'll see what would change before anything does. Where both have a record, the newer one wins.", style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { importer.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }) { Text("Choose a file…") }

                message?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }

                Section("Delete everything")
                Text("Removes every edition, your reading state, preferences and profile from this phone, and destroys the encryption key. This can't be undone.", style = MaterialTheme.typography.bodyMedium)
                Button(
                    onClick = { confirmWipe = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                ) { Text("Delete all local data…") }

                TextButton(onClick = onDismiss, modifier = Modifier.padding(top = 8.dp)) { Text("Close") }
            }
        }
    }

    needPassphraseFor?.let { bytes ->
        AlertDialog(
            onDismissRequest = { needPassphraseFor = null; importPassphrase = "" },
            title = { Text("This file is locked") },
            text = {
                OutlinedTextField(
                    value = importPassphrase, onValueChange = { importPassphrase = it }, singleLine = true,
                    label = { Text("Passphrase") }, visualTransformation = PasswordVisualTransformation(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val pass = importPassphrase.toCharArray()
                    needPassphraseFor = null; importPassphrase = ""
                    scope.launch { message = try { open(bytes, pass); null } catch (e: Exception) { failure(e) } }
                }) { Text("Unlock") }
            },
            dismissButton = { TextButton(onClick = { needPassphraseFor = null; importPassphrase = "" }) { Text("Cancel") } },
        )
    }

    pendingImport?.let { (snapshot, preview) ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Import this copy?") },
            text = {
                Text(
                    "Reading records: ${preview.readings.added} new, ${preview.readings.replaced} newer than yours, ${preview.readings.kept} kept as they are.\n" +
                        "Preferences and profile: ${preview.settings} will be replaced.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    scope.launch {
                        message = try { PersonalData(app.data.await()).apply(snapshot); "Imported. Reopen an edition to see your places." } catch (e: Exception) { failure(e) }
                    }
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("Cancel") } },
        )
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            title = { Text("Delete everything on this phone?") },
            text = { Text("All editions, reading state, preferences and your profile will be erased, and the encryption key destroyed. Export first if you want a copy.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmWipe = false
                    scope.launch {
                        try {
                            app.data.await().wipe()
                            // The open storage is gone; start again cleanly in a fresh process.
                            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                            android.os.Process.killProcess(android.os.Process.myPid())
                        } catch (e: Exception) {
                            message = failure(e)
                        }
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmWipe = false }) { Text("Keep my data") } },
        )
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
}

/** Reads at most [limit] bytes, so a huge file can't fill memory. (readNBytes needs Android 13.) */
private fun readAtMost(stream: java.io.InputStream, limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (out.size() < limit) {
        val n = stream.read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}
