package com.ofirpaz.digestdesk.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ofirpaz.digestdesk.core.designsystem.DeskFonts
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme

// Small, live examples of each focus helper, drawn with the current settings, so a switch never has to be
// understood from its description alone.

private const val SAMPLE = "Wide networks learn simple functions first. Only later do they fit the noise in the data, which is why early stopping often helps."
private val LINES = listOf(
    "Wide networks learn simple functions",
    "first. Only later do they fit the noise",
    "in the data, which is why early",
    "stopping often helps generalization.",
)

@Composable
private fun sampleStyle(): TextStyle = TextStyle(fontFamily = DeskFonts.ReadingText, fontSize = 14.sp, lineHeight = 21.sp, color = MaterialTheme.colorScheme.onSurface)

@Composable
private fun Frame(background: Color = MaterialTheme.colorScheme.background, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).background(background)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
    ) { content() }
}

@Composable
internal fun RulerPreview(lines: Int, dim: Int) {
    val bg = MaterialTheme.colorScheme.background
    Frame {
        Column {
            LINES.forEachIndexed { i, line ->
                val inBand = i in 1 until 1 + lines.coerceIn(1, 3)
                Box(Modifier.fillMaxWidth().height(21.dp)) {
                    Text(line, style = sampleStyle())
                    if (!inBand) Box(Modifier.matchParentSize().background(bg.copy(alpha = dim / 100f)))
                }
            }
        }
    }
}

@Composable
internal fun SpotlightPreview(dim: Int) {
    val faded = 1f - dim / 100f
    Frame {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("The gist: a training run that measures its own complexity.", style = sampleStyle(), color = MaterialTheme.colorScheme.onSurface.copy(alpha = faded))
            Text("The idea: count the bits needed to describe the weights.", style = sampleStyle())
            Text("Why it matters: it predicts which models generalize.", style = sampleStyle(), color = MaterialTheme.colorScheme.onSurface.copy(alpha = faded))
        }
    }
}

@Composable
internal fun SpacingPreview(letter: Float, word: Float, para: Float) {
    Frame {
        Column(verticalArrangement = Arrangement.spacedBy((para * 10).dp)) {
            // Compose has no word spacing; wider gaps are shown with extra space between words.
            val gap = " ".repeat(1 + (word / 0.12f).toInt())
            Text("Wide networks learn simple functions first.".replace(" ", gap), style = sampleStyle().copy(letterSpacing = letter.em))
            Text("Then they fit the noise.".replace(" ", gap), style = sampleStyle().copy(letterSpacing = letter.em))
        }
    }
}

@Composable
internal fun TintPreview(tint: String, strength: Int) {
    val dark = DeskTheme.palette.bg.let { ((it shr 16 and 0xFF) + (it shr 8 and 0xFF) + (it and 0xFF)) / 3 < 128 }
    val colors = if (dark) mapOf("cream" to 0x2A2619, "sepia" to 0x2E2617, "blue" to 0x18222F, "green" to 0x17261C, "gray" to 0x26272A)
    else mapOf("cream" to 0xF7F0DC, "sepia" to 0xF0E2C4, "blue" to 0xE2EBF7, "green" to 0xE2F1E5, "gray" to 0xE6E7E9)
    val base = MaterialTheme.colorScheme.background
    val c = colors[tint]?.let { Color(0xFF000000.toInt() or it).copy(alpha = strength / 100f).compositeOver(base) } ?: base
    Frame(background = c) { Text(SAMPLE, style = sampleStyle()) }
}

@Composable
internal fun BoldPreview(strength: Int) {
    val text = buildAnnotatedString {
        SAMPLE.split(" ").forEachIndexed { i, w ->
            if (i > 0) append(" ")
            val k = if (w.any { it.isLetter() }) maxOf(1, Math.round(w.length * strength / 100f)) else 0
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(w.take(k)) }
            append(w.drop(k))
        }
    }
    Frame { Text(text, style = sampleStyle()) }
}

@Composable
internal fun SectionsPreview() {
    Frame {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            Text("Only this section is on screen.", style = sampleStyle())
            Text("Section 2 of 7 · Quick takes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { i ->
                    Box(Modifier.height(6.dp).width(if (i == 1) 14.dp else 6.dp).clip(CircleShape)
                        .background(if (i == 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("‹ Previous"); Pill("Next ›")
            }
        }
    }
}

@Composable
private fun Pill(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
internal fun TimerPreview(minutes: Int) {
    Frame {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("ISSUE 6 · ≈ 4 min left · ⏱ ${minutes - 1}:42", style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("A countdown in the top bar. When it ends: a soft buzz and \"Take a 3-minute break?\"", style = sampleStyle())
        }
    }
}

@Composable
internal fun DistractionFreePreview() {
    Frame {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MiniPhone(bars = true)
            Text("→", style = sampleStyle())
            MiniPhone(bars = false)
            Text("Just the text. Tap the top edge for the bar.", style = sampleStyle(), modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun MiniPhone(bars: Boolean) {
    Column(
        Modifier.size(width = 40.dp, height = 64.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp)),
    ) {
        if (bars) Box(Modifier.fillMaxWidth().height(9.dp).background(MaterialTheme.colorScheme.surfaceVariant))
        Column(Modifier.padding(4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(if (bars) 5 else 7) { Box(Modifier.fillMaxWidth(if (it % 3 == 2) 0.6f else 1f).height(2.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))) }
        }
    }
}
