package com.ofirpaz.digestdesk.feature.reader

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.core.designsystem.ThemeMode
import kotlin.math.roundToInt

/**
 * The "Aa" sheet: theme, text and the reading helpers. Every change shows at once on the page behind it,
 * which stays visible (the sheet has no dark scrim).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReadingSheet(
    prefs: ReadingPrefs,
    onChange: (ReadingPrefs) -> Unit,
    textSizeSp: Float,
    onTextSize: (Int) -> Unit,
    theme: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    onReadAloud: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Any hand-made change becomes the custom preset and switches helpers on.
    val edit: (ReadingPrefs) -> Unit = { onChange(it.copy(preset = "custom", enabled = true)) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        scrimColor = Color.Black.copy(alpha = 0.08f),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Reading", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text("Helpers", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Switch(checked = prefs.enabled, onCheckedChange = { onChange(prefs.copy(enabled = it)) }, modifier = Modifier.semantics { contentDescription = "Reading helpers on or off" })
            }
            Label("Presets")
            Chips(ReadingPrefs.PRESETS + ("custom" to "Custom"), prefs.preset.takeIf { prefs.enabled } ?: "off") { name ->
                if (name == "custom") onChange(prefs.copy(enabled = true, preset = "custom")) else onChange(ReadingPrefs.preset(name, prefs))
            }
            Text(
                "Try them and keep what helps. Evidence for each is mixed; letter spacing has the best support (for dyslexia).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Section("Theme")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val modes = listOf(ThemeMode.System to "Auto", ThemeMode.Light to "Light", ThemeMode.Sepia to "Sepia", ThemeMode.Dark to "Dark")
                modes.forEachIndexed { i, (mode, label) ->
                    SegmentedButton(selected = theme == mode, onClick = { onTheme(mode) }, shape = SegmentedButtonDefaults.itemShape(i, modes.size)) { Text(label) }
                }
            }

            Section("Text")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Size", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { onTextSize(-1) }, enabled = TextSizes.canShrink(textSizeSp)) { Text("A−") }
                Text("${textSizeSp.toInt()}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 14.dp))
                OutlinedButton(onClick = { onTextSize(1) }, enabled = TextSizes.canGrow(textSizeSp)) { Text("A+") }
            }
            Label("Font")
            Chips(ReadingPrefs.FONTS, prefs.font) { edit(prefs.copy(font = it)) }
            Slide("Line spacing", prefs.lineHeight, 1.3f..2.2f, "%.1f".format(prefs.lineHeight)) { edit(prefs.copy(lineHeight = it)) }
            Slide("Letter spacing", prefs.letter, 0f..0.12f, if (prefs.letter < 0.005f) "Normal" else "+%.2f em".format(prefs.letter)) { edit(prefs.copy(letter = it)) }
            Slide("Word spacing", prefs.word, 0f..0.32f, if (prefs.word < 0.01f) "Normal" else "+%.2f em".format(prefs.word)) { edit(prefs.copy(word = it)) }
            Slide("Paragraph spacing", prefs.para, 0.5f..2f, "%.1f em".format(prefs.para)) { edit(prefs.copy(para = it)) }
            Toggle("Wide column", "Longer lines on the inner screen", prefs.wide) { edit(prefs.copy(wide = it)) }

            Section("Helpers")
            Label("Tint")
            Chips(ReadingPrefs.TINTS, prefs.tint) { edit(prefs.copy(tint = it)) }
            if (prefs.tint != "none") Slide("Tint strength", prefs.tintStrength.toFloat(), 10f..100f, "${prefs.tintStrength}%") { edit(prefs.copy(tintStrength = it.roundToInt())) }

            Toggle("Focus ruler", "A clear band over the lines you're reading", prefs.ruler) { edit(prefs.copy(ruler = it)) }
            if (prefs.ruler) {
                Slide("Band height", prefs.rulerLines.toFloat(), 1f..5f, "${prefs.rulerLines} lines", steps = 3) { edit(prefs.copy(rulerLines = it.roundToInt())) }
                Slide("Dim around it", prefs.rulerDim.toFloat(), 0f..80f, "${prefs.rulerDim}%") { edit(prefs.copy(rulerDim = it.roundToInt())) }
            }
            Toggle("Paragraph spotlight", "Fades everything but the paragraph you're on", prefs.spotlight) { edit(prefs.copy(spotlight = it)) }
            if (prefs.spotlight) Slide("Fade others", prefs.spotDim.toFloat(), 0f..80f, "${prefs.spotDim}%") { edit(prefs.copy(spotDim = it.roundToInt())) }
            if (prefs.ruler || prefs.spotlight) Slide("Reading line", prefs.rulerPos.toFloat(), 25f..60f, "${prefs.rulerPos}% down") { edit(prefs.copy(rulerPos = it.roundToInt())) }
            Toggle("Fixation bolding", "Bolds the start of each word. Some readers like it; studies show no clear gain.", prefs.bold) { edit(prefs.copy(bold = it)) }
            if (prefs.bold) Slide("Bold part", prefs.boldStrength.toFloat(), 20f..60f, "${prefs.boldStrength}%") { edit(prefs.copy(boldStrength = it.roundToInt())) }
            Toggle("One section at a time", "Next and Previous at the bottom", prefs.sections) { edit(prefs.copy(sections = it)) }
            Toggle("Focus timer", "A gentle nudge after ${prefs.timerMinutes} minutes", prefs.timer) { edit(prefs.copy(timer = it)) }
            if (prefs.timer) Chips(listOf("10", "15", "25", "45").map { it to "$it min" }, prefs.timerMinutes.toString()) { edit(prefs.copy(timerMinutes = it.toInt())) }
            Toggle("Distraction-free", "Hides the bars. Tap the top edge to bring them back.", prefs.distractionFree) { edit(prefs.copy(distractionFree = it)) }

            Section("Read aloud")
            Slide("Speed", prefs.speechRate, 0.7f..2f, "%.1f×".format(prefs.speechRate)) { onChange(prefs.copy(speechRate = (it * 10).roundToInt() / 10f)) }
            Button(onClick = onReadAloud, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Read aloud from here")
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 14.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Text(title.uppercase(), style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Chips(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) -> FilterChip(selected = key == selected, onClick = { onPick(key) }, label = { Text(label) }) }
    }
}

@Composable
private fun Toggle(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun Slide(title: String, value: Float, range: ClosedFloatingPointRange<Float>, shown: String, steps: Int = 0, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, steps = steps)
    }
}
