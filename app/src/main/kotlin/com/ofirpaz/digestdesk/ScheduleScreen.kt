package com.ofirpaz.digestdesk

import androidx.compose.foundation.clickable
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
import androidx.compose.material3.ExtendedFloatingActionButton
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
import com.ofirpaz.digestdesk.core.data.DigestRequest
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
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
    var now by remember { mutableStateOf(ZonedDateTime.now(Slots.ZONE)) }
    LaunchedEffect(Unit) { while (true) { delay(60_000); now = ZonedDateTime.now(Slots.ZONE) } }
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
    var getNow by rememberSaveable { mutableStateOf(false) }
    var wish by rememberSaveable { mutableStateOf("") }
    val paused = s.control.pausedUntil?.takeIf { it > now.toLocalDate().toString() }

    Box(modifier.fillMaxSize()) {
        DeskList(title = "Schedule", subtitle = "Spotlight on Mondays, Issue on Thursdays · Israel time", bottomPadding = 96) {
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
        ExtendedFloatingActionButton(
            onClick = { getNow = true },
            text = { Text("Get it now") },
            icon = { Icon(Icons.Default.Send, contentDescription = null) },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    acting?.let { slot ->
        SlotSheet(slot, slots, now, onDismiss = { acting = null },
            onSkip = { vm.skip(slot.date, it); acting = null },
            onDelay = { vm.delay(slot.date, it); acting = null })
    }
    if (pausing) PauseDialog(now.toLocalDate(), onDismiss = { pausing = false }) { vm.pause(it); pausing = false }
    if (getNow) GetNowSheet(fireConfigured, onDismiss = { getNow = false }) { f, a, t -> vm.requestNow(f, a, t); getNow = false }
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
        "That evening, 19:46" to usual.toLocalDate().atTime(19, 46),
        "The next morning" to usual.plusDays(1),
        "Two days later" to usual.plusDays(2),
    ).filter { ok(it.second) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                "${if (slot.kind == "spotlight") "Spotlight" else "Issue"} · ${LocalDate.parse(slot.date).format(dayFormat)}",
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            val item = @Composable { text: String, onClick: () -> Unit ->
                ListItem(headlineContent = { Text(text) }, modifier = Modifier.clickable(onClick = onClick), colors = ListItemDefaults.colors(containerColor = Color.Transparent))
            }
            if (slot.state == SlotState.Skipped) item("Don't skip") { onSkip(false) } else item("Skip this one") { onSkip(true) }
            if (slot.delayedTo != null) item("Back to the usual time") { onDelay(null) }
            Text("DELAY", style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            options.forEach { (label, t) -> item("$label · ${t.format(dayFormat)} ${t.format(timeFormat)}") { onDelay(t.toString().take(16)) } }
            item("Pick a time…") { custom = true }
            if (options.isEmpty()) Muted("No delay fits before the next edition.", Modifier.padding(horizontal = 24.dp))
        }
    }
    if (custom) {
        val time = rememberTimePickerState(initialHour = usual.hour, initialMinute = usual.minute, is24Hour = true)
        var dayOffset by remember { mutableStateOf(0) }
        AlertDialog(
            onDismissRequest = { custom = false },
            title = { Text("Delay to") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    SingleChoiceSegmentedButtonRow {
                        listOf("Same day", "+1 day", "+2 days").forEachIndexed { i, l ->
                            SegmentedButton(selected = dayOffset == i, onClick = { dayOffset = i }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(l) }
                        }
                    }
                    TimePicker(time, Modifier.padding(top = 12.dp))
                }
            },
            confirmButton = {
                val t = usual.toLocalDate().plusDays(dayOffset.toLong()).atTime(time.hour, time.minute)
                TextButton(onClick = { custom = false; onDelay(t.toString().take(16)) }, enabled = ok(t)) { Text(if (ok(t)) "Delay" else "Too close") }
            },
            dismissButton = { TextButton(onClick = { custom = false }) { Text("Cancel") } },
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GetNowSheet(canStart: Boolean, onDismiss: () -> Unit, onGo: (format: String, audience: String, text: String) -> Unit) {
    var format by rememberSaveable { mutableStateOf("spotlight") }
    var audience by rememberSaveable { mutableStateOf("me") }
    var text by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Get an edition now", style = MaterialTheme.typography.titleLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("spotlight" to "Spotlight", "issue" to "Issue").forEachIndexed { i, (k, l) ->
                    SegmentedButton(selected = format == k, onClick = { format = k }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
                }
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("me" to "Just me", "all" to "Me + friends").forEachIndexed { i, (k, l) ->
                    SegmentedButton(selected = audience == k, onClick = { audience = k }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
                }
            }
            OutlinedTextField(value = text, onValueChange = { text = it.take(1_000) }, label = { Text("Focus (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            Muted(
                if (canStart) "It starts right away and usually lands in 15 to 25 minutes."
                else "It goes out with the next digest run. To start runs from here, add the task's API trigger in Settings.",
            )
            Button(onClick = { onGo(format, audience, text) }, modifier = Modifier.fillMaxWidth()) { Text(if (canStart) "Start" else "Request") }
        }
    }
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
