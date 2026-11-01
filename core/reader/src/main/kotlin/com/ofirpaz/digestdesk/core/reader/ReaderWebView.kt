package com.ofirpaz.digestdesk.core.reader

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/** The reader's web view, owned by [controller]. It looks like a native page: no browser bars, zoom or tap flashes. */
@Composable
public fun ReaderWebView(controller: ReaderController, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { context -> controller.createWebView(context) },
        modifier = modifier,
        onRelease = { controller.release() },
    )
}
