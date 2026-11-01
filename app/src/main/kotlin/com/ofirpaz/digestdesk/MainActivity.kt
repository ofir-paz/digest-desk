package com.ofirpaz.digestdesk

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.core.model.EditionIds
import com.ofirpaz.digestdesk.feature.library.LibraryViewModel
import kotlinx.coroutines.flow.MutableSharedFlow

class MainActivity : ComponentActivity() {
    /** Ctrl+\\ on a keyboard asks to show or hide the sidebar. */
    private val sidebarShortcut = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Editions to open from links: digest emails, notifications and digestdesk://edition/<id>. */
    private val openRequests = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 1)

    private val library: LibraryViewModel by viewModels {
        viewModelFactory {
            initializer {
                val app = application as DigestDeskApp
                LibraryViewModel(
                    data = { app.data.await() },
                    // The application's resolver, so the view model never holds on to this activity.
                    openStream = { uri -> app.contentResolver.openInputStream(uri) },
                )
            }
        }
    }

    private val desk: DeskViewModel by viewModels { viewModelFactory { initializer { DeskViewModel(application as DigestDeskApp) } } }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        val app = application as DigestDeskApp
        setContent {
            val theme by app.theme.collectAsStateWithLifecycle()
            DeskTheme(mode = theme) {
                AppRoot(app = app, library = library, desk = desk, sidebarShortcut = sidebarShortcut, openRequests = openRequests)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        SyncScheduler.now(this)   // coming back to the app: catch up
    }

    private fun handle(intent: Intent?) {
        val uri = intent?.data ?: return
        val id = when {
            uri.scheme == "digestdesk" && uri.host == "edition" -> uri.lastPathSegment
            uri.scheme == "https" && uri.host == "claude.ai" -> uri.fragment
            else -> null
        }
        if (id != null && EditionIds.isValid(id)) openRequests.tryEmit(id)
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACKSLASH && event.isCtrlPressed) {
            sidebarShortcut.tryEmit(Unit)
            return true
        }
        return super.onKeyShortcut(keyCode, event)
    }
}
