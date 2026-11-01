package com.ofirpaz.digestdesk

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.core.designsystem.ThemeMode
import com.ofirpaz.digestdesk.feature.library.LibraryViewModel
import kotlinx.coroutines.flow.MutableSharedFlow

class MainActivity : ComponentActivity() {
    /** Ctrl+\\ on a keyboard asks to show or hide the sidebar. */
    private val sidebarShortcut = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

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

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DeskTheme(mode = ThemeMode.System) {
                AppRoot(app = application as DigestDeskApp, library = library, sidebarShortcut = sidebarShortcut)
            }
        }
    }

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACKSLASH && event.isCtrlPressed) {
            sidebarShortcut.tryEmit(Unit)
            return true
        }
        return super.onKeyShortcut(keyCode, event)
    }
}
