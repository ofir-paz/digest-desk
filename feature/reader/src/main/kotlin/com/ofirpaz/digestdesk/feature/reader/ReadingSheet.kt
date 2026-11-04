package com.ofirpaz.digestdesk.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ofirpaz.digestdesk.core.designsystem.ThemeMode
import com.ofirpaz.digestdesk.core.designsystem.ThemeSwatches
import kotlin.math.roundToInt

/** "Aa": the everyday settings only. Theme, size, font, line spacing, column width. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TextSheet(
    prefs: ReadingPrefs,
    onChange: (ReadingPrefs) -> Unit,
    textSizeSp: Float,
    onTextSize: (Int) -> Unit,
    theme: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    wideScreen: Boolean,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), scrimColor = Color.Black.copy(alpha = 0.08f)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ThemeSwatches(theme, onTheme)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Text size", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { onTextSize(-1) }, enabled = TextSizes.canShrink(textSizeSp)) { Text("A−") }
                Text("${textSizeSp.toInt()}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 14.dp))
                OutlinedButton(onClick = { onTextSize(1) }, enabled = TextSizes.canGrow(textSizeSp)) { Text("A+") }
            }
            Chips(ReadingPrefs.FONTS, prefs.font) { onChange(prefs.copy(font = it)) }
            Slide("Line spacing", prefs.lineHeight, 1.3f..2.2f, "%.1f".format(prefs.lineHeight)) { onChange(prefs.copy(lineHeight = it)) }
            if (wideScreen) Toggle("Wide column", "Longer lines on the inner screen", prefs.wide) { onChange(prefs.copy(wide = it)) }
        }
    }
}

/**
 * The glasses button: focus helpers. Presets first; under them each helper is one switch, with its
 * fine-tuning folded away under "Adjust".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FocusSheet(prefs: ReadingPrefs, onChange: (ReadingPrefs) -> Unit, onDismiss: () -> Unit) {
    val edit: (ReadingPrefs) -> Unit = { onChange(it.copy(preset = "custom", enabled = true)) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false), scrimColor = Color.Black.copy(alpha = 0.08f)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Focus helpers", style = MaterialTheme.typography.titleLarge)
                    Text("Try one, keep what helps.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = prefs.enabled && prefs.anyOn, onCheckedChange = { on -> onChange(if (on && !prefs.anyOn) ReadingPrefs.preset("focus", prefs) else prefs.copy(enabled = on)) },
                    modifier = Modifier.semantics { contentDescription = "All focus helpers on or off" })
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PRESET_CARDS.forEach { (key, title, detail) ->
                    PresetCard(title, detail, selected = prefs.enabled && prefs.preset == key) { onChange(ReadingPrefs.preset(key, prefs)) }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Helper("Focus ruler", "A clear band over the lines you're reading", prefs.ruler, { edit(prefs.copy(ruler = it)) }, { RulerPreview(prefs.rulerLines, prefs.rulerDim) }) {
                Slide("Band height", prefs.rulerLines.toFloat(), 1f..5f, "${prefs.rulerLines} lines", steps = 3) { edit(prefs.copy(rulerLines = it.roundToInt())) }
                Slide("Dim around it", prefs.rulerDim.toFloat(), 0f..80f, "${prefs.rulerDim}%") { edit(prefs.copy(rulerDim = it.roundToInt())) }
                Slide("Position", prefs.rulerPos.toFloat(), 25f..60f, "${prefs.rulerPos}% down") { edit(prefs.copy(rulerPos = it.roundToInt())) }
            }
            Helper("Paragraph spotlight", "Fades everything but the paragraph you're on", prefs.spotlight, { edit(prefs.copy(spotlight = it)) }, { SpotlightPreview(prefs.spotDim) }) {
                Slide("Fade others", prefs.spotDim.toFloat(), 0f..80f, "${prefs.spotDim}%") { edit(prefs.copy(spotDim = it.roundToInt())) }
            }
            val spaced = prefs.letter > 0.005f || prefs.word > 0.01f || prefs.para > 0.55f
            Helper("Extra spacing", "More room between letters, words and paragraphs", spaced, { on ->
                edit(if (on) prefs.copy(letter = 0.04f, word = 0.1f, para = 1.2f) else prefs.copy(letter = 0f, word = 0f, para = 0.5f))
            }, { if (spaced) SpacingPreview(prefs.letter, prefs.word, prefs.para) else SpacingPreview(0.04f, 0.1f, 1.2f) }) {
                Slide("Letters", prefs.letter, 0f..0.12f, "+%.2f em".format(prefs.letter)) { edit(prefs.copy(letter = it)) }
                Slide("Words", prefs.word, 0f..0.32f, "+%.2f em".format(prefs.word)) { edit(prefs.copy(word = it)) }
                Slide("Paragraphs", prefs.para, 0.5f..2f, "%.1f em".format(prefs.para)) { edit(prefs.copy(para = it)) }
            }
            Helper("Tint", "A soft colour behind the text", prefs.tint != "none", { edit(prefs.copy(tint = if (it) "cream" else "none")) }, { TintPreview(if (prefs.tint == "none") "cream" else prefs.tint, prefs.tintStrength) }) {
                Chips(ReadingPrefs.TINTS.drop(1), prefs.tint) { edit(prefs.copy(tint = it)) }
                Slide("Strength", prefs.tintStrength.toFloat(), 10f..100f, "${prefs.tintStrength}%") { edit(prefs.copy(tintStrength = it.roundToInt())) }
            }
            Helper("Bold word starts", "Some readers like it; studies show no clear gain", prefs.bold, { edit(prefs.copy(bold = it)) }, { BoldPreview(prefs.boldStrength) }) {
                Slide("Bold part", prefs.boldStrength.toFloat(), 20f..60f, "${prefs.boldStrength}%") { edit(prefs.copy(boldStrength = it.roundToInt())) }
            }
            Helper("One section at a time", "Previous and Next at the bottom", prefs.sections, { edit(prefs.copy(sections = it)) }, { SectionsPreview() })
            Helper("Focus timer", "A gentle nudge after ${prefs.timerMinutes} minutes", prefs.timer, { edit(prefs.copy(timer = it)) }, { TimerPreview(prefs.timerMinutes) }) {
                Chips(listOf("10", "15", "25", "45").map { it to "$it min" }, prefs.timerMinutes.toString()) { edit(prefs.copy(timerMinutes = it.toInt())) }
            }
            Helper("Distraction-free", "Hides the bars. Tap the top edge to bring them back.", prefs.distractionFree, { edit(prefs.copy(distractionFree = it)) }, { DistractionFreePreview() })
        }
    }
}

private val PRESET_CARDS = listOf(
    Triple("off", "Off", "Plain reading"),
    Triple("calm", "Calm", "Spacing and a tint"),
    Triple("focus", "Focus", "Ruler and spotlight"),
    Triple("deep", "Deep focus", "One section, ruler, timer, no bars"),
    Triple("listen", "Listen", "Read aloud with highlight"),
)

@Composable
private fun PresetCard(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface, label = "preset")
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.width(132.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, minLines = 2, maxLines = 2)
        }
    }
}

/** One helper: a switch, and when it has settings, an "Adjust" fold that is closed until asked. */
@Composable
private fun Helper(
    title: String,
    detail: String,
    on: Boolean,
    onToggle: (Boolean) -> Unit,
    preview: @Composable () -> Unit = {},
    adjust: (@Composable () -> Unit)? = null,
) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = on, onCheckedChange = onToggle)
        }
        preview()
        if (adjust != null && on) {
            val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
            Row(
                Modifier.clickable(role = Role.Button, onClickLabel = if (open) "Hide settings" else "Adjust") { open = !open }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Adjust", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp).rotate(turn))
            }
            AnimatedVisibility(open) { Column(Modifier.padding(start = 4.dp)) { adjust() } }
        }
    }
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
        Row(Modifier.fillMaxWidth()) {
            Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, steps = steps)
    }
}
