package com.ofirpaz.digestdesk

import android.os.Bundle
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

class MainActivity : ComponentActivity() {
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
                AppRoot(app = application as DigestDeskApp, library = library)
            }
        }
    }
}
