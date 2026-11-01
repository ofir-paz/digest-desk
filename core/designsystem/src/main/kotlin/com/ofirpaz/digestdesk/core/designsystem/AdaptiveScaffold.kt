package com.ofirpaz.digestdesk.core.designsystem

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Screen widths (dp) where the layout changes. They match the Material window size class breakpoints. */
public object Breakpoints {
    /** From here the list and the reader can be on screen together (the inner screen of a foldable). */
    public const val WIDE: Int = 600

    /** From here the sidebar pushes the reader aside. Below it the sidebar slides over the reader instead. */
    public const val PUSH: Int = 840
}

/**
 * The app's layout: a reader (the [content]) and a sidebar (the list, with its rail).
 *
 * - **Compact** (the cover screen): the sidebar is a whole screen, shown or not. No animation.
 * - **Wide, pushing** (inner screen, landscape): the sidebar sits beside the reader. The reader's width
 *   changes at once, in one step; the sidebar then slides, so the page reflows once, not on every frame.
 * - **Wide, overlay** (inner screen, narrower): the sidebar slides over the reader with a scrim, so the
 *   reader's text is never squeezed.
 *
 * The [content] stays in the same place in the tree through every change, so the reader's web view (and
 * the paragraph being read) survives folding and unfolding.
 */
@Composable
public fun AdaptiveScaffold(
    wide: Boolean,
    pushes: Boolean,
    sidebarVisible: Boolean,
    sidebarWidth: Dp,
    onSidebarChange: (Boolean) -> Unit,
    sidebar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val bg = MaterialTheme.colorScheme.background
    // Wide: the sidebar is a fixed width. Compact: it is the whole screen, handled below.
    val slide by animateDpAsState(
        targetValue = if (sidebarVisible) 0.dp else -sidebarWidth,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow),
        label = "sidebar",
    )

    Box(modifier.fillMaxSize().background(bg)) {
        // The reader never moves in the tree; only its start padding changes.
        val start = if (wide && pushes && sidebarVisible) sidebarWidth else 0.dp
        Box(Modifier.fillMaxSize().padding(start = start)) { content() }

        if (!wide) {
            // Cover screen: the list is a whole screen on top of the reader (when asked for).
            if (sidebarVisible) Box(Modifier.fillMaxSize().background(bg)) { sidebar() }
        } else {
            if (!pushes && sidebarVisible) {
                // Overlay mode: tap outside to dismiss.
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSidebarChange(false) },
                )
            }
            if (sidebarVisible || slide > -sidebarWidth) {
                Box(
                    Modifier.fillMaxHeight().width(sidebarWidth).offset(x = slide).background(bg),
                ) { sidebar() }
            }
            if (!sidebarVisible) {
                // A thin strip at the left edge: drag right to bring the sidebar back. It claims the strip from
                // the system's back gesture so the swipe isn't taken.
                Box(
                    Modifier.align(Alignment.CenterStart).fillMaxHeight().width(24.dp).systemGestureExclusion()
                        .pointerInput(Unit) {
                            var travelled = 0f
                            detectHorizontalDragGestures(onDragStart = { travelled = 0f }) { _, dx ->
                                travelled += dx
                                if (travelled > 48f) { travelled = Float.MIN_VALUE; onSidebarChange(true) }
                            }
                        },
                )
            }
        }
    }
}
