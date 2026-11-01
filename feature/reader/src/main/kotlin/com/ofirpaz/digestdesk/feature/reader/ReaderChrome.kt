package com.ofirpaz.digestdesk.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.filled.Share
import com.ofirpaz.digestdesk.core.designsystem.DeskIcons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme

/** What the button at the left of the top bar does: go back (cover screen) or show/hide the sidebar (inner screen). */
public sealed interface ReaderNavigation {
    public data class Back(public val onBack: () -> Unit) : ReaderNavigation
    public data class Sidebar(public val visible: Boolean, public val onToggle: () -> Unit) : ReaderNavigation
}

/** Height of the reader's top bar below the status bar. The page reserves this much space at the top. */
public val ReaderTopBarHeight: Dp = 56.dp

/**
 * The reader's bars around the page: a top bar that slides away while reading down and returns when you
 * scroll up, a hairline of progress, and a scrim that keeps the status icons readable over text. The page
 * itself is [content].
 */
@Composable
public fun ReaderChrome(
    kicker: String,
    title: String,
    progress: Float,
    barVisible: Boolean,
    read: Boolean,
    navigation: ReaderNavigation,
    onOutline: () -> Unit,
    onReading: () -> Unit,
    helpersOn: Boolean?,
    onToggleHelpers: () -> Unit,
    onToggleRead: () -> Unit,
    onShare: () -> Unit,
    snackbar: SnackbarHostState,
    modifier: Modifier = Modifier,
    extraMenu: @Composable (dismiss: () -> Unit) -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val bg = MaterialTheme.colorScheme.background
    val statusTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }

    Box(modifier.fillMaxSize().background(bg)) {
        content()

        // Keeps clock and battery icons readable when text scrolls under them.
        Box(Modifier.fillMaxWidth().height(statusTop).background(bg.copy(alpha = 0.92f)).align(Alignment.TopStart))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(top = statusTop).height(2.dp).align(Alignment.TopStart)
                .semantics { contentDescription = "${(progress * 100).toInt()} percent read" },
            color = MaterialTheme.colorScheme.primary,
            trackColor = Color.Transparent,
        )

        AnimatedVisibility(
            visible = barVisible,
            modifier = Modifier.align(Alignment.TopStart),
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
        ) {
            TopBar(kicker, title, read, navigation, onOutline, onReading, helpersOn, onToggleHelpers, onToggleRead, onShare, extraMenu)
        }

        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SnackbarHost(snackbar)
            bottomBar()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopBar(
    kicker: String,
    title: String,
    read: Boolean,
    navigation: ReaderNavigation,
    onOutline: () -> Unit,
    onReading: () -> Unit,
    helpersOn: Boolean?,
    onToggleHelpers: () -> Unit,
    onToggleRead: () -> Unit,
    onShare: () -> Unit,
    extraMenu: @Composable (dismiss: () -> Unit) -> Unit,
) {
    var moreMenu by remember { mutableStateOf(false) }
    // contentColor is stated outright: with a translucent surface color Material can't work out which icon
    // color matches, and icons fall back to black, which vanishes on the dark theme.
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
            Row(Modifier.height(ReaderTopBarHeight).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                when (navigation) {
                    is ReaderNavigation.Back ->
                        IconButton(onClick = navigation.onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to library") }
                    is ReaderNavigation.Sidebar ->
                        IconButton(onClick = navigation.onToggle) {
                            Icon(DeskIcons.Sidebar, contentDescription = if (navigation.visible) "Hide sidebar" else "Show sidebar")
                        }
                }
                Column(Modifier.weight(1f).semantics { heading() }, verticalArrangement = Arrangement.Center) {
                    Text(kicker, style = DeskTheme.type.kicker, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (helpersOn != null) {
                    // The quick toggle: the current helpers on or off. A long press opens the settings.
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .combinedClickable(onClick = onToggleHelpers, onLongClick = onReading, role = Role.Switch)
                            .semantics { contentDescription = if (helpersOn) "Reading helpers on" else "Reading helpers off" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            DeskIcons.Glasses, contentDescription = null,
                            tint = if (helpersOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        )
                    }
                }
                IconButton(onClick = onReading) {
                    Text("Aa", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { contentDescription = "Reading settings" })
                }
                IconButton(onClick = onOutline) { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Outline") }
                Box {
                    IconButton(onClick = { moreMenu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More options") }
                    DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(if (read) "Mark as unread" else "Mark as read") },
                            leadingIcon = { if (read) Icon(Icons.Default.Check, contentDescription = null) },
                            onClick = { moreMenu = false; onToggleRead() },
                        )
                        DropdownMenuItem(
                            text = { Text("Share link") },
                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                            onClick = { moreMenu = false; onShare() },
                        )
                        extraMenu { moreMenu = false }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
