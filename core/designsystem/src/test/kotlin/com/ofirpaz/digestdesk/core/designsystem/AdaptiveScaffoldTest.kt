package com.ofirpaz.digestdesk.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class AdaptiveScaffoldTest {
    @get:Rule
    val compose = createComposeRule()

    @Composable
    private fun Layout(wide: Boolean, pushes: Boolean, visible: Boolean) {
        AdaptiveScaffold(
            wide = wide, pushes = pushes, sidebarVisible = visible, sidebarWidth = 412.dp, onSidebarChange = {},
            sidebar = { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp)) { Text("SIDEBAR") } },
        ) { Box(Modifier.fillMaxSize().padding(16.dp)) { Text("READER") } }
    }

    private fun shot(name: String, wide: Boolean, pushes: Boolean, visible: Boolean) {
        compose.setContent { DeskTheme(mode = ThemeMode.Light) { Layout(wide, pushes, visible) } }
        compose.waitForIdle()
        compose.onNode(isRoot()).captureRoboImage("build/outputs/roborazzi/layout-$name.png")
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun coverShowsTheListAlone() {
        shot("cover-list", wide = false, pushes = false, visible = true)
        compose.onNodeWithText("SIDEBAR").assertExists()
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xxhdpi")
    fun coverShowsTheReaderAlone() {
        shot("cover-reader", wide = false, pushes = false, visible = false)
        compose.onNodeWithText("READER").assertExists()
    }

    @Test @Config(qualifiers = "w900dp-h700dp-xxhdpi")
    fun landscapeSidebarPushesTheReader() {
        shot("inner-landscape-open", wide = true, pushes = true, visible = true)
        // The reader starts where the sidebar ends: its text is pushed right by the sidebar's width (412) plus padding.
        val left = compose.onNodeWithText("READER").getBoundsInRoot().left
        assertTrue("reader pushed aside, text at $left", left.value >= 412f)
    }

    @Test @Config(qualifiers = "w900dp-h700dp-xxhdpi")
    fun hidingTheSidebarGivesTheReaderTheWholeWidth() {
        shot("inner-landscape-hidden", wide = true, pushes = true, visible = false)
        assertEquals(16f, compose.onNodeWithText("READER").getBoundsInRoot().left.value, 0.5f)
    }

    @Test @Config(qualifiers = "w721dp-h900dp-xxhdpi")
    fun portraitSidebarSlidesOverWithoutSqueezingTheReader() {
        shot("inner-portrait-open", wide = true, pushes = false, visible = true)
        assertEquals("the reader keeps its full width underneath", 16f, compose.onNodeWithText("READER").getBoundsInRoot().left.value, 0.5f)
        compose.onNodeWithText("SIDEBAR").assertExists()
    }
}
