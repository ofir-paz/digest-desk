package com.ofirpaz.digestdesk.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the theme on the JVM so fonts and colors can be looked at before they reach a phone. This is
 * an approximation of a real device, not a replacement for one. Images go to build/outputs/roborazzi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ThemeShowcaseTest {
    @get:Rule
    val compose = createComposeRule()

    private fun shot(name: String, mode: ThemeMode) {
        compose.setContent { DeskTheme(mode = mode) { Showcase() } }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    // Cover screen: narrow and tall. Inner screen: wide and nearly square.
    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun coverLight() = shot("cover-light", ThemeMode.Light)

    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun coverDark() = shot("cover-dark", ThemeMode.Dark)

    @Test
    @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun coverSepia() = shot("cover-sepia", ThemeMode.Sepia)

    @Test
    @Config(qualifiers = "w840dp-h900dp-xxhdpi")
    fun innerLight() = shot("inner-light", ThemeMode.Light)

    // What a phone set to Hebrew does to an app that declares supportsRtl: the whole layout direction
    // arrives as right-to-left. (Robolectric's qualifier alone doesn't, so it is forced here.) The
    // app's text is English, so the theme must keep it left-to-right.
    @Test
    @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun coverSystemSaysRtlDark() {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                DeskTheme(mode = ThemeMode.Dark) { Showcase() }
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/cover-system-says-rtl-dark.png")

        // Text starts at the left padding (24 dp) and the first button sits left of the second.
        val gist = compose.onNodeWithText("The gist").getBoundsInRoot()
        assertEquals(24f, gist.left.value, 0.5f)
        val save = compose.onNodeWithText("Save paper").getBoundsInRoot()
        val open = compose.onNodeWithText("Open on arXiv").getBoundsInRoot()
        assertTrue("buttons keep their order", save.left < open.left)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onRoot() =
        onNode(androidx.compose.ui.test.isRoot())
}

@Composable
private fun Showcase() {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("ISSUE 5 · THU 29 OCT", style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("How many bits is a trained network?", style = DeskTheme.type.readingDisplay, color = MaterialTheme.colorScheme.onBackground)
            Text(
                "A training run that measures its own complexity, and features that turn out to be plain neurons.",
                style = DeskTheme.type.readingBody,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("The gist", style = DeskTheme.type.readingHeading, color = MaterialTheme.colorScheme.onBackground)
            Text(
                "Body text is Source Serif 4 at 18 sp with a 1.6 line height. arXiv:2606.31282 shows in mono.",
                style = DeskTheme.type.readingBody,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text("arXiv:2606.31282 · 10.48550/arXiv.2606.31282", style = DeskTheme.type.mono, color = MaterialTheme.colorScheme.onSurface)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = {}) { Text("Save paper") }
                OutlinedButton(onClick = {}) { Text("Open on arXiv") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val c = DeskTheme.colors
                listOf(c.you, c.angle, c.ok, c.bad, c.warn).plus(c.series).forEach {
                    Box(Modifier.size(28.dp).background(it, RoundedCornerShape(6.dp)))
                }
            }
            Text("Your angle this issue", style = MaterialTheme.typography.titleMedium, color = DeskTheme.colors.angle)
            Text("Interface text uses IBM Plex Sans.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
