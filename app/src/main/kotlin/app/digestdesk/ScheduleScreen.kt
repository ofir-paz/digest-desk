package app.digestdesk

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.digestdesk.core.data.DigestRequest
import app.digestdesk.core.designsystem.DeskTheme
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

/** The next editions and what will happen to each, with skip, delay, pause, "Get it now" and wishes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(vm: DeskViewModel, onOpenEdition: (String) -> Unit, modifier: Modifier = Modifier) {
    val s by vm.schedule.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = ZonedDateTime.now() } }
    ScheduleContent(s, settings.fireConfigured, now, ScheduleActions(vm::skip, vm::delay, vm::pause, vm::requestNow, vm::wish, vm::cancelRequest), onOpenEdition, modifier)
}

/** What the schedule screen can do. */
class ScheduleActions(
    val skip: (date: String, skip: Boolean) -> Unit,
    val delay: (date: String, until: String?) -> Unit,
    val pause: (until: String?) -> Unit,
    val requestNow: (format: String, audience: String, text: String) -> Unit,
    val wish: (String) -> Unit,
    val cancel: (String) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleContent(s: ScheduleState, fireConfigured: Boolean, now: ZonedDateTime, vm: ScheduleActions, onOpenEdition: (String) -> Unit, modifier: Modifier = Modifier) {

    val run = s.run
    val writing = run?.takeIf { it.state == "writing" && runCatching { Instant.parse(it.at).isAfter(Instant.now().minusSeconds(7_200)) }.getOrDefault(false) }
    val slots = Slots.upcoming(s.task, s.control, now, 4, writing?.slot)
    var acting by remember { mutableStateOf<Slot?>(null) }
    var pausing by remember { mutableStateOf(false) }
    var wish by rememberSaveable { mutableStateOf("") }
    val paused = s.control.pausedUntil?.takeIf { it > now.toLocalDate().toString() }

    Box(modifier.fillMaxSize()) {
        DeskList(title = "Schedule", subtitle = scheduleLine(s.task), bottomPadding = 24) {
            if (writing != null) {
                item(key = "writing") {
                    DeskCard(highlight = true) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Being written now", style = MaterialTheme.typography.titleMedium)
                            Muted("${writing.edition?.let { prettyId(it) } ?: "An edition"} usually lands 15 to 25 minutes after it starts.")
                        }
                    }
                }
            }
            if (paused != null) {
                item(key = "paused") {
                    DeskCard(highlight = true) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Paused until ${LocalDate.parse(paused).format(dayFormat)}", style = MaterialTheme.typography.titleMedium)
                                Muted("Every edition before then is skipped.")
                            }
                            Button(onClick = { vm.pause(null) }) { Text("Resume") }
                        }
                    }
                }
            }
            item(key = "now-label") { SectionLabel("Want one now?") }
            item(key = "now") { GetNowCard(onGo = { f, t -> vm.requestNow(f, "me", t) }) }
            item(key = "next-label") { SectionLabel("Coming up") }
            items(slots, key = { it.date + it.kind }) { slot ->
                SlotRow(slot) { acting = slot }
            }
            item(key = "pause") {
                if (paused == null) OutlinedButton(onClick = { pausing = true }) { Text("Pause for a while…") }
            }
            if (!s.task.enabled) item(key = "disabled") { Muted("The digest task is switched off at the moment.") }

            val nowRequests = s.requests.filter { it.type == "now" }.take(5)
            if (nowRequests.isNotEmpty()) {
                item(key = "req-label") { SectionLabel("Your requests") }
                items(nowRequests, key = { "r-" + it.id }) { r -> RequestRow(r, onOpenEdition, onCancel = { vm.cancel(r.id) }) }
            }

            item(key = "wish-label") { SectionLabel("Wishes for upcoming editions") }
            item(key = "wish-field") {
                OutlinedTextField(
                    value = wish, onValueChange = { wish = it.take(500) }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("For example: more on state-space model generalization") },
                    trailingIcon = {
                        IconButton(onClick = { vm.wish(wish); wish = "" }, enabled = wish.isNotBlank()) { Icon(Icons.Default.Send, contentDescription = "Send wish") }
                    },
                )
            }
            items(s.requests.filter { it.type == "next" }.take(10), key = { "w-" + it.id }) { r -> RequestRow(r, onOpenEdition, onCancel = { vm.cancel(r.id) }) }
        }
    }

    acting?.let { slot ->
        SlotSheet(slot, slots, now, onDismiss = { acting = null },
            onSkip = { vm.skip(slot.date, it); acting = null },
            onDelay = { vm.delay(slot.date, it); acting = null })
    }
    if (pausing) PauseDialog(now.toLocalDate(), onDismiss = { pausing = false }) { vm.pause(it); pausing = false }
}

private fun prettyId(id: String): String = id.split('-').let { if (it.size == 2) "${it[0].replaceFirstChar(Char::uppercase)} #${it[1]}" else id }

@Composable
private fun SlotRow(slot: Slot, onClick: () -> Unit) {
    val (label, strong) = when (slot.state) {
        SlotState.Scheduled -> "Scheduled" to false
        SlotState.Skipped -> "Skipped" to true
        SlotState.Delayed -> "Delayed to ${slot.start.format(timeFormat)}${if (slot.start.toLocalDate().toString() != slot.date) " " + slot.start.format(dayFormat) else ""}" to true
        SlotState.Paused -> "Paused" to true
        SlotState.Writing -> "Being written" to true
        SlotState.Disabled -> "Off" to true
    }
    DeskCard(Modifier.clickable(role = Role.Button, onClickLabel = "Skip or delay", onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (slot.kind == "spotlight") "SPOTLIGHT" else "ISSUE", style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "${LocalDate.parse(slot.date).format(dayFormat)} · ${slot.start.format(timeFormat)}",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (slot.state == SlotState.Skipped || slot.state == SlotState.Paused) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
            Tag(label, strong = strong)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlotSheet(slot: Slot, all: List<Slot>, now: ZonedDateTime, onDismiss: () -> Unit, onSkip: (Boolean) -> Unit, onDelay: (String?) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    val usual = slot.usual
    // A delay must be at least 15 minutes away and end at least an hour before the next slot.
    val next = all.firstOrNull { it.date > slot.date }?.usual
    fun ok(t: LocalDateTime) = t.isAfter(now.toLocalDateTime().plusMinutes(15)) && (next == null || t.isBefore(next.minusHours(1)))
    val options = listOf(
        "3 hours later" to usual.plusHours(3),
        "That evening" to usual.toLocalDate().atTime(19, 46),
        "The next morning" to usual.plusDays(1),
        "Two days later" to usual.plusDays(2),
    ).filter { ok(it.second) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        SlotSheetBody(slot, usual, options, onSkip, onDelay) { custom = true }
    }
    if (custom) {
        CustomDelay(usual, ::ok, onDismiss = { custom = false }, onDelay = { custom = false; onDelay(it) })
    }
}

@Composable
internal fun SlotSheetBody(slot: Slot, usual: LocalDateTime, options: List<Pair<String, LocalDateTime>>, onSkip: (Boolean) -> Unit, onDelay: (String?) -> Unit, onCustom: () -> Unit) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(if (slot.kind == "spotlight") "Spotlight" else "Issue", style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.onSurface)
                Muted("Due ${usual.format(dayFormat)} at ${usual.format(timeFormat)}" + (slot.delayedTo?.let { " · moved to ${LocalDateTime.parse(it).format(dayFormat)} ${LocalDateTime.parse(it).format(timeFormat)}" } ?: ""))
            }
            val skipped = slot.state == SlotState.Skipped
            SheetRow(if (skipped) "Don't skip it" else "Skip this one", if (skipped) "It comes at its usual time" else "No edition this time", null) { onSkip(!skipped) }
            if (slot.delayedTo != null) SheetRow("Back to the usual time", "${usual.format(dayFormat)}", usual.format(timeFormat)) { onDelay(null) }
            HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            Text("Move it to", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            options.forEach { (label, t) -> SheetRow(label, t.format(dayFormat), t.format(timeFormat)) { onDelay(t.toString().take(16)) } }
            SheetRow("Another time…", "Pick a day and time", null, onCustom)
            if (options.isEmpty()) Muted("No quick option fits before the next edition.", Modifier.padding(horizontal = 24.dp))
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomDelay(usual: LocalDateTime, ok: (LocalDateTime) -> Boolean, onDismiss: () -> Unit, onDelay: (String) -> Unit) {
    run {
        val time = rememberTimePickerState(initialHour = usual.hour, initialMinute = usual.minute, is24Hour = true)
        var dayOffset by remember { mutableStateOf(0) }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Move it to") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SingleChoiceSegmentedButtonRow {
                        listOf("That day", "Next day", "Day after").forEachIndexed { i, l ->
                            SegmentedButton(selected = dayOffset == i, onClick = { dayOffset = i }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
                        }
                    }
                    TimePicker(time, Modifier.padding(top = 12.dp))
                }
            },
            confirmButton = {
                val t = usual.toLocalDate().plusDays(dayOffset.toLong()).atTime(time.hour, time.minute)
                TextButton(onClick = { onDelay(t.toString().take(16)) }, enabled = ok(t)) { Text(if (ok(t)) "Move" else "Too close") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PauseDialog(today: LocalDate, onDismiss: () -> Unit, onPause: (String) -> Unit) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = today.plusWeeks(1).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        selectableDates = object : androidx.compose.material3.SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis > today.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPause(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
            }, enabled = state.selectedDateMillis != null) { Text("Pause") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state, title = { Text("Pause until", Modifier.padding(start = 24.dp, top = 16.dp)) })
    }
}

/** One row of the slot sheet: what it does on the left, the new time large on the right. */
@Composable
private fun SheetRow(title: String, detail: String, time: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Muted(detail)
        }
        if (time != null) Text(time, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
    }
}

/** "Want one now?": pick a Spotlight or an Issue, optionally say what it should be about, and send. */
@Composable
private fun GetNowCard(onGo: (format: String, text: String) -> Unit) {
    var format by rememberSaveable { mutableStateOf("spotlight") }
    var text by rememberSaveable { mutableStateOf("") }
    var sent by rememberSaveable { mutableStateOf(false) }
    DeskCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KindChoice("Spotlight", "One ${LocalNouns.current.one}, in depth\n5–10 min", format == "spotlight", Modifier.weight(1f)) { format = "spotlight"; sent = false }
                KindChoice("Issue", "Several ${LocalNouns.current.many}\n10–20 min", format == "issue", Modifier.weight(1f)) { format = "issue"; sent = false }
            }
            OutlinedTextField(
                value = text, onValueChange = { text = it.take(1_000); sent = false }, modifier = Modifier.fillMaxWidth(), minLines = 2,
                label = { Text("Anything specific? (optional)") },
                placeholder = { Text("For example: the newest work on in-context learning theory") },
            )
            if (sent) Muted("Asked for. It usually arrives in 15 to 25 minutes; it shows under Your requests.")
            Button(onClick = { onGo(format, text.trim()); sent = true; text = "" }, enabled = !sent, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (format == "issue") "Write an Issue now" else "Write a Spotlight now")
            }
        }
    }
}

@Composable
private fun KindChoice(title: String, detail: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(14.dp))
            .border(if (selected) 2.dp else 1.dp, if (selected) c.primary else c.outlineVariant, RoundedCornerShape(14.dp))
            .background(if (selected) c.primary.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = if (selected) c.primary else c.onSurface)
        Muted(detail)
    }
}

/** "Spotlight Mon · Issue Thu · 08:00, Israel time", from the digest's own schedule. */
private fun scheduleLine(task: app.digestdesk.core.data.TaskInfo): String {
    if (task.slots.isEmpty()) return "Nothing on a schedule: editions come when you ask"
    val names = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    fun days(kind: String) = task.slots.filter { it.kind == kind }.map { names[(it.weekday - 1).coerceIn(0, 6)] }
    val parts = listOfNotNull(
        days("spotlight").takeIf { it.isNotEmpty() }?.let { "Spotlight " + it.joinToString(", ") },
        days("issue").takeIf { it.isNotEmpty() }?.let { "Issue " + it.joinToString(", ") },
    )
    val time = task.slots.map { it.time }.distinct().singleOrNull()?.let { " · $it" }.orEmpty()
    val zone = if (task.zone.normalized() == ZoneOffset.UTC) "UTC" else task.zone.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH).removeSuffix(" Time")
    return parts.joinToString(" · ") + time + ", $zone time"
}

@Composable
private fun RequestRow(r: DigestRequest, onOpenEdition: (String) -> Unit, onCancel: () -> Unit) {
    val result = r.resultEdition
    DeskCard(if (result != null) Modifier.clickable { onOpenEdition(result) } else Modifier) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val title = if (r.type == "now") "${if (r.format == "issue") "Issue" else "Spotlight"} for ${if (r.audience == "all") "you and friends" else "you"}" else r.text
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (r.type == "now" && r.text.isNotBlank()) Muted("Focus: ${r.text}")
                r.note?.takeIf { it.isNotBlank() }?.let { Muted(it) }
                if (result != null) Text("Open ${prettyId(result)} ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            val label = when (r.status) {
                "pending" -> "Waiting"; "running" -> "Being written"; "done" -> "✓ Done"; "declined" -> "Declined"; "failed" -> "Failed"; else -> r.status
            }
            Column(horizontalAlignment = Alignment.End) {
                Tag(label, strong = r.status == "running" || r.status == "pending")
                if (r.status == "pending") TextButton(onClick = onCancel) { Text("Cancel") }
            }
        }
    }
}
