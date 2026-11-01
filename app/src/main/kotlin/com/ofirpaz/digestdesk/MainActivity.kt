package com.ofirpaz.digestdesk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.core.designsystem.ThemeMode

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DeskTheme(mode = ThemeMode.System) {
                HomeScreen(app = application as DigestDeskApp)
            }
        }
    }
}
