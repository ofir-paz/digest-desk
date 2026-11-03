package com.ofirpaz.digestdesk.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ofirpaz.digestdesk.core.designsystem.DeskIcons
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme

/**
 * How the reader is framed. Cover screen: a back button. Inner screen: close the edition, and show or
 * hide the sidebar.
 */
public sealed interface ReaderNavigation {
    public data class Back(public val onBack: () -> Unit) : ReaderNavigation
    public data class Sidebar(public val visible: Boolean, public val onToggle: () -> Unit, public val onClose: () -> Unit) : ReaderNavigation
}

/** What the reader's buttons do. */
public class ReaderActions(
    public val onOutline: () -> Unit,
    public val onText: () -> Unit,
    public val onFocus: () -> Unit,
    public val onToggleHelpers: () -> Unit,
    public val onReadAloud: () -> Unit,
    public val onToggleRead: () -> Unit,
    public val onShare: () -> Unit,
)

/** Height of the bar below the status bar: with buttons on the cover screen, a title strip on the inner screen. */
public fun readerTopBarHeight(wide: Boolean): Dp = if (wide) 48.dp else 56.dp

/** On the inner screen the buttons sit in a column at the right edge, in reach of the right thumb. */
public val ReaderActionRailWidth: Dp = 64.dp

/**
 * The reader's frame around the page. The bars stay put while reading (they only leave in distraction-free
 * mode) and are opaque, so text never shows through them. Their top padding includes the camera cutout,
 * which stays even when the status bar is hidden.
 */
@Composable
public fun ReaderChrome(
    kicker: String,
    title: String,
    progress: () -> Float,
    barVisible: Boolean,
    read: Boolean,
    navigation: ReaderNavigation,
    actions: ReaderActions,
    helpersOn: Boolean,
    snackbar: SnackbarHostState,
    modifier: Modifier = Modifier,
    extraMenu: @Composable (dismiss: () -> Unit) -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val bg = MaterialTheme.colorScheme.background
    val wide = navigation is ReaderNavigation.Sidebar

    Box(modifier.fillMaxSize().background(bg)) {
        content()

        AnimatedVisibility(
            visible = barVisible,
            modifier = Modifier.align(Alignment.TopStart),
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
        ) {
            TopBar(kicker, title, progress, read, navigation, actions, helpersOn, extraMenu)
        }
        if (navigation is ReaderNavigation.Sidebar) {
            AnimatedVisibility(
                visible = barVisible,
                modifier = Modifier.align(Alignment.CenterEnd),
                enter = slideInHorizontally { it } + fadeIn(),
                exit = slideOutHorizontally { it } + fadeOut(),
            ) {
                ActionRail(navigation, actions, read, helpersOn, extraMenu)
            }
        }

        Column(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp, end = if (wide) ReaderActionRailWidth else 0.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SnackbarHost(snackbar)
            bottomBar()
        }
    }
}

@Composable
private fun TopBar(
    kicker: String,
    title: String,
    progress: () -> Float,
    read: Boolean,
    navigation: ReaderNavigation,
    actions: ReaderActions,
    helpersOn: Boolean,
    extraMenu: @Composable (dismiss: () -> Unit) -> Unit,
) {
    val wide = navigation is ReaderNavigation.Sidebar
    Surface(color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))) {
            Row(
                Modifier.height(readerTopBarHeight(wide)).fillMaxWidth().padding(end = if (wide) ReaderActionRailWidth else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (navigation is ReaderNavigation.Back) {
                    IconButton(onClick = navigation.onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to library") }
                } else {
                    Box(Modifier.width(24.dp))
                }
                Column(Modifier.weight(1f).semantics { heading() }, verticalArrangement = Arrangement.Center) {
                    Text(kicker, style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!wide) {
                    FocusButton(helpersOn, actions)
                    IconButton(onClick = actions.onText) { AaLabel() }
                    IconButton(onClick = actions.onOutline) { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Outline") }
                    MoreButton(read, actions, withReadAloud = true, extraMenu = extraMenu)
                }
            }
            LinearProgressIndicator(
                progress = { progress().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.dp).semantics { contentDescription = "${(progress() * 100).toInt()} percent read" },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                drawStopIndicator = {},
            )
        }
    }
}

/** Inner screen: the reader's buttons in a column at the right edge, centred where the thumb rests. */
@Composable
private fun ActionRail(nav: ReaderNavigation.Sidebar, actions: ReaderActions, read: Boolean, helpersOn: Boolean, extraMenu: @Composable (dismiss: () -> Unit) -> Unit) {
    Row(Modifier.fillMaxHeight()) {
        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Surface(color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxHeight().width(ReaderActionRailWidth - 1.dp)) {
            Column(
                Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            ) {
                RailButton(Icons.Default.Close, "Close this edition", nav.onClose)
                RailButton(DeskIcons.Sidebar, if (nav.visible) "Hide the sidebar" else "Show the sidebar", nav.onToggle, active = nav.visible)
                HorizontalDivider(Modifier.width(32.dp).padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                IconButton(onClick = actions.onText) { AaLabel() }
                FocusButton(helpersOn, actions)
                RailButton(Icons.AutoMirrored.Filled.List, "Outline", actions.onOutline)
                RailButton(DeskIcons.Headphones, "Read aloud", actions.onReadAloud)
                MoreButton(read, actions, withReadAloud = false, extraMenu = extraMenu)
            }
        }
    }
}

@Composable
private fun RailButton(icon: ImageVector, label: String, onClick: () -> Unit, active: Boolean = false) {
    val tint by animateColorAsState(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, label = "rail")
    IconButton(onClick = onClick) { Icon(icon, contentDescription = label, tint = tint) }
}

@Composable
private fun AaLabel() {
    Text("Aa", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { contentDescription = "Text and theme" })
}

/** The glasses: tap for the focus helpers; a long press switches them all on or off. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FocusButton(on: Boolean, actions: ReaderActions) {
    val tint by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, label = "focus")
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .combinedClickable(onClick = actions.onFocus, onLongClick = actions.onToggleHelpers, role = Role.Button, onLongClickLabel = "Switch focus helpers on or off")
            .semantics { contentDescription = if (on) "Focus helpers, on" else "Focus helpers" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(DeskIcons.Glasses, contentDescription = null, tint = tint)
        if (on) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
    }
}

@Composable
private fun MoreButton(read: Boolean, actions: ReaderActions, withReadAloud: Boolean, extraMenu: @Composable (dismiss: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More options") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (withReadAloud) {
                DropdownMenuItem(text = { Text("Read aloud") }, leadingIcon = { Icon(DeskIcons.Headphones, null) }, onClick = { open = false; actions.onReadAloud() })
            }
            DropdownMenuItem(
                text = { Text(if (read) "Mark as unread" else "Mark as read") },
                leadingIcon = { Icon(Icons.Default.Check, contentDescription = null, tint = if (read) MaterialTheme.colorScheme.primary else Color.Transparent) },
                onClick = { open = false; actions.onToggleRead() },
            )
            DropdownMenuItem(text = { Text("Share papers") }, leadingIcon = { Icon(Icons.Default.Share, null) }, onClick = { open = false; actions.onShare() })
            extraMenu { open = false }
        }
    }
}
