package app.digestdesk

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.digestdesk.core.data.Interest
import app.digestdesk.core.data.Profile
import app.digestdesk.core.data.parseProfile
import kotlinx.coroutines.delay

/** Subjects offered when there is no profile yet. Anyone can rate, rename, remove or add. */
val DEFAULT_INTERESTS: List<Interest> = listOf(
    Interest("Learning theory & generalization", 3.0, "PAC-Bayes, NTK, double descent, benign overfitting"),
    Interest("Mechanistic interpretability", 3.0, "circuits, superposition, sparse autoencoders, probing"),
    Interest("Training dynamics & optimization", 3.0, "grokking, edge of stability, loss landscapes, optimizers"),
    Interest("Reinforcement learning", 3.0, "world models, exploration, offline RL, planning, RL theory"),
    Interest("LLM architectures & efficiency", 3.0, "attention variants, SSMs, MoE, long context, quantization"),
    Interest("Generative modeling", 3.0, "diffusion, flow matching, score matching, optimal transport"),
    Interest("Vision & multimodal", 3.0, "VLMs, video generation, 3D, robotics perception"),
    Interest("Representation learning", 3.0, "self-supervised and contrastive learning, representational geometry"),
    Interest("LLM reasoning & post-training", 3.0, "RLHF, DPO, verifiable rewards, test-time compute"),
    Interest("NLP & multilingual", 3.0, "cross-lingual transfer, low-resource languages"),
    Interest("Probabilistic & Bayesian ML", 3.0, "variational inference, MCMC, uncertainty"),
    Interest("AI safety & alignment", 3.0, "evaluations, robustness, oversight"),
)

@Composable
fun ProfileScreen(vm: DeskViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val loaded by vm.profile.collectAsStateWithLifecycle()
    val current = loaded ?: return
    var draft by remember(current.updatedAt == null) { mutableStateOf(current.withDefaults()) }
    // Saves a moment after the last change; each save goes to your private repo with the next sync.
    LaunchedEffect(draft) {
        if (draft.sameAs(current.withDefaults())) return@LaunchedEffect
        delay(1_200)
        vm.saveProfile(draft)
    }
    BackHandler { vm.saveProfile(draft); onBack() }
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().take(200_000).toByteArray().toString(Charsets.UTF_8) }
        } catch (_: Exception) {
            null
        }
        val imported = text?.let(::parseProfile)
        if (imported != null) draft = imported.copy(updatedAt = draft.updatedAt, schedule = imported.schedule ?: draft.schedule)
        else android.widget.Toast.makeText(context, "That file isn't a profile", android.widget.Toast.LENGTH_SHORT).show()
    }
    ProfileContent(
        draft, { draft = it }, onBack = { vm.saveProfile(draft); onBack() },
        saved = draft.sameAs(current.withDefaults()) && current.updatedAt != null,
        onOpenFile = { pick.launch(arrayOf("*/*")) },
        modifier = modifier,
    )
}

private fun Profile.sameAs(o: Profile) = copy(updatedAt = null) == o.copy(updatedAt = null)

private fun Profile.withDefaults(): Profile = if (interests.isEmpty() && updatedAt == null) copy(interests = DEFAULT_INTERESTS) else this

@Composable
fun ProfileContent(p: Profile, onChange: (Profile) -> Unit, onBack: () -> Unit, saved: Boolean, onOpenFile: () -> Unit = {}, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var importing by remember { mutableStateOf(false) }
    var newTopic by rememberSaveable { mutableStateOf("") }

    DeskList(
        title = "Profile & interests",
        kicker = "YOU",
        subtitle = if (saved) "Saved · your digest reads this before each edition" else "Changes save by themselves",
        modifier = modifier,
        actions = { IconButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to settings") } },
    ) {
        item(key = "intro") {
            Muted("Private: kept on this phone, encrypted, and in your private data repo, where only your digest reads it. Rate how much you want of each subject; the digest picks by these weights, and never skips the big news.")
        }
        item(key = "import") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Muted("Easiest: let Claude interview you, then paste the profile it gives you. It starts from what's here.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { openInterview(context, p.takeIf { it.updatedAt != null }) }) { Text("Update with Claude") }
                    OutlinedButton(onClick = {
                        val clip = clipboardText(context).orEmpty()
                        val parsed = parseProfile(clip)
                        if (parsed != null) onChange(parsed.copy(updatedAt = p.updatedAt, schedule = parsed.schedule ?: p.schedule)) else importing = true
                    }) { Text("Paste") }
                }
                TextButton(onClick = onOpenFile) { Text("Open a profile file") }
            }
        }

        item(key = "digest-label") { SectionLabel("Your digest") }
        item(key = "digest-title") {
            OutlinedTextField(
                p.title, { onChange(p.copy(title = it.take(80))) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text("Name") }, placeholder = { Text(Profile.DEFAULT_TITLE) },
            )
        }
        item(key = "focus") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = p.papers, onClick = { onChange(p.copy(focus = Profile.FOCUS_PAPERS)) }, label = { Text("Research papers") })
                FilterChip(selected = !p.papers, onClick = { onChange(p.copy(focus = Profile.FOCUS_GENERAL)) }, label = { Text("Articles & news") })
            }
        }
        item(key = "quiz") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("A quiz at the end", style = MaterialTheme.typography.bodyLarge)
                    Muted("A few questions to check what stuck.")
                }
                Switch(checked = p.quiz, onCheckedChange = { onChange(p.copy(quiz = it)) })
            }
        }

        item(key = "interests-label") { SectionLabel("Interests · 1 to 5") }
        itemsIndexed(p.interests, key = { _, it -> "i-" + it.topic.lowercase() }) { i, interest ->
            InterestRow(
                interest,
                onLevel = { lv -> onChange(p.copy(interests = p.interests.toMutableList().also { it[i] = interest.copy(level = lv) })) },
                onRemove = { onChange(p.copy(interests = p.interests.filterIndexed { k, _ -> k != i })) },
            )
        }
        item(key = "add") {
            OutlinedTextField(
                value = newTopic, onValueChange = { newTopic = it.take(80) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Add a subject") },
                trailingIcon = {
                    IconButton(enabled = newTopic.isNotBlank() && p.interests.none { it.topic.equals(newTopic.trim(), true) }, onClick = {
                        onChange(p.copy(interests = p.interests + Interest(newTopic.trim(), 3.0)))
                        newTopic = ""
                    }) { Icon(Icons.Default.Add, contentDescription = "Add subject") }
                },
            )
        }

        item(key = "about-label") { SectionLabel("About you") }
        item(key = "about") { Field("Who you are", "Studies, work, background, what you're fluent in", p.about) { onChange(p.copy(about = it)) } }
        item(key = "research") { Field("What you're working on now", "Projects, research, open questions", p.research) { onChange(p.copy(research = it)) } }
        item(key = "knows") { Field("What you already know well", "So the digest doesn't explain the basics", p.knows) { onChange(p.copy(knows = it)) } }
        item(key = "wants") { Field("What you want from the digest", "Goals, and topics that should win a tie", p.wants) { onChange(p.copy(wants = it)) } }
        item(key = "sources") { Field("Sources", "Ones you like, and ones to avoid", p.sources) { onChange(p.copy(sources = it)) } }
        item(key = "style") { Field("How to write", "Depth, math, length, tone", p.style) { onChange(p.copy(style = it)) } }
    }

    if (importing) ImportDialog(onDismiss = { importing = false }) { text ->
        parseProfile(text)?.let { onChange(it.copy(updatedAt = p.updatedAt, schedule = it.schedule ?: p.schedule)) }
        importing = false
    }
}

@Composable
internal fun InterestRow(interest: Interest, onLevel: (Double) -> Unit, onRemove: () -> Unit) {
    DeskCard {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(interest.topic, style = MaterialTheme.typography.titleSmall)
                    if (interest.detail.isNotBlank()) Text(interest.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                }
                Text(
                    levelLabel(interest.level.coerceIn(1.0, 5.0)), style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp),
                )
                IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Remove ${interest.topic}", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
            Slider(
                value = interest.level.toFloat(),
                onValueChange = { onLevel(Math.round(it * 2) / 2.0) },
                valueRange = 1f..5f, steps = 7,
                modifier = Modifier.padding(end = 12.dp).semantics {
                    contentDescription = "How much you want ${interest.topic}"
                    stateDescription = "${levelLabel(interest.level)} of 5"
                },
            )
        }
    }
}

private fun levelLabel(l: Double): String = if (l % 1.0 == 0.0) l.toInt().toString() else l.toString()

@Composable
private fun Field(label: String, hint: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { onChange(it.take(4_000)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
        label = { Text(label) }, placeholder = { Text(hint) }, minLines = 3,
    )
}

/** Pasting a profile by hand. Hands back the text once it reads as a profile. */
@Composable
internal fun ImportDialog(onDismiss: () -> Unit, onImport: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    val parsed = remember(text) { parseProfile(text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paste a profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Muted("Paste the profile Claude gave you (the JSON). It replaces what's here.")
                OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 280.dp), placeholder = { Text("{ \"about\": … }") })
                if (text.isNotBlank()) {
                    Text(
                        parsed?.let { "Found ${it.interests.size} subjects and ${listOf(it.about, it.research, it.knows, it.wants).count(String::isNotBlank)} written sections." }
                            ?: "That doesn't look like a profile yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (parsed != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = { Button(enabled = parsed != null, onClick = { onImport(text) }) { Text("Use it") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
