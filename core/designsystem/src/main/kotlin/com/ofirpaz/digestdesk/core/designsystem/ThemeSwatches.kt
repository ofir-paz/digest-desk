package com.ofirpaz.digestdesk.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Picks the colour theme by showing each one: a small page in its own colours with an "Aa" in its ink.
 * "Auto" is half light, half dark.
 */
@Composable
public fun ThemeSwatches(selected: ThemeMode, onSelect: (ThemeMode) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf(ThemeMode.System to "Auto", ThemeMode.Light to "Light", ThemeMode.Sepia to "Sepia", ThemeMode.Dark to "Dark").forEach { (mode, label) ->
            Swatch(mode, label, mode == selected) { onSelect(mode) }
        }
    }
}

@Composable
private fun Swatch(mode: ThemeMode, label: String, on: Boolean, onClick: () -> Unit) {
    val ring by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "ring")
    val width by animateDpAsState(if (on) 3.dp else 1.dp, label = "ringWidth")
    val light = Palettes.Light
    val dark = Palettes.Dark
    val p = when (mode) { ThemeMode.Sepia -> Palettes.Sepia; ThemeMode.Dark -> dark; else -> light }
    Column(
        Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = on }.padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val fill = if (mode == ThemeMode.System) {
            Modifier.background(Brush.horizontalGradient(0.5f to Color(0xFF000000.toInt() or light.bg), 0.5f to Color(0xFF000000.toInt() or dark.bg)))
        } else {
            Modifier.background(Color(0xFF000000.toInt() or p.bg))
        }
        Box(Modifier.size(52.dp).clip(CircleShape).then(fill).border(width, ring, CircleShape), contentAlignment = Alignment.Center) {
            if (mode == ThemeMode.System) {
                // Half light, half dark: each half's letter in that half's ink.
                Row {
                    Text("A", color = Color(0xFF000000.toInt() or light.ink), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = DeskFonts.ReadingDisplay)
                    Text("a", color = Color(0xFF000000.toInt() or dark.ink), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = DeskFonts.ReadingDisplay)
                }
            } else {
                Text("Aa", color = Color(0xFF000000.toInt() or p.ink), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, fontFamily = DeskFonts.ReadingDisplay)
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}
