package com.ofirpaz.digestdesk.feature.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.core.designsystem.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class ReaderChromeScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    @Composable
    private fun Chrome(barVisible: Boolean, read: Boolean = false, progress: Float = 0.42f, navigation: ReaderNavigation = ReaderNavigation.Back {}) {
        val snackbar = remember { SnackbarHostState() }
        ReaderChrome(
            kicker = "ISSUE 5 · THU 29 OCT", title = "How many bits is an invented network?",
            progress = { progress }, barVisible = barVisible, read = read,
            navigation = navigation, actions = ReaderActions({}, {}, {}, {}, {}, {}, {}), helpersOn = true, snackbar = snackbar,
        ) {
            // Stands in for the web page.
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(start = 24.dp, end = 24.dp, top = 140.dp)) {
                Text("The page is drawn here by the web view.", color = MaterialTheme.colorScheme.onBackground)
            }
        }
    }

    private fun shot(name: String, mode: ThemeMode = ThemeMode.Light, content: @Composable () -> Unit) {
        compose.setContent { DeskTheme(mode = mode) { content() } }
        compose.onNode(isRoot()).captureRoboImage("build/outputs/roborazzi/reader-$name.png")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun barLight() = shot("bar-light") { Chrome(barVisible = true) }

    @Test @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun barDark() = shot("bar-dark", ThemeMode.Dark) { Chrome(barVisible = true, read = true) }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun barHidden() = shot("bar-hidden") { Chrome(barVisible = false, progress = 0.7f) }

    @Test @Config(qualifiers = "w840dp-h900dp-xxhdpi")
    fun barWide() = shot("bar-inner") { Chrome(barVisible = true) }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun readingSheet() {
        compose.setContent {
            DeskTheme(mode = ThemeMode.Light) {
                Chrome(barVisible = true)
                FocusSheet(prefs = ReadingPrefs.preset("focus", ReadingPrefs()), onChange = {}, onDismiss = {})
            }
        }
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/reader-focus-sheet.png")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-night-xxhdpi")
    fun textSheet() {
        compose.setContent {
            DeskTheme(mode = ThemeMode.Dark) {
                Chrome(barVisible = true)
                TextSheet(ReadingPrefs(), {}, 18f, {}, ThemeMode.Dark, {}, wideScreen = false, onDismiss = {})
            }
        }
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/reader-text-sheet.png")
    }

    @Test @Config(qualifiers = "w704dp-h780dp-night-xxhdpi")
    fun innerRail() = shot("inner-rail", ThemeMode.Dark) { Chrome(barVisible = true, navigation = ReaderNavigation.Sidebar(false, {}, {})) }

    @Test @Config(qualifiers = "w411dp-h1400dp-xxhdpi")
    fun helperPreviews() = shot("helper-previews") {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(16.dp)) {
            RulerPreview(2, 45); SpotlightPreview(60); SpacingPreview(0.04f, 0.1f, 1.2f); TintPreview("cream", 70)
            BoldPreview(40); SectionsPreview(); TimerPreview(15); DistractionFreePreview()
        }
    }
}
