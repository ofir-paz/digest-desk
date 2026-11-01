package com.ofirpaz.digestdesk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ofirpaz.digestdesk.core.designsystem.DeskTheme
import com.ofirpaz.digestdesk.core.security.KeyProtection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface VaultState {
    data object Opening : VaultState
    data class Ready(val protection: KeyProtection) : VaultState
    data object Failed : VaultState
}

/** Phase 1a placeholder. The library replaces it in 1b. */
@Composable
fun HomeScreen(app: DigestDeskApp) {
    var state: VaultState by remember { mutableStateOf(VaultState.Opening) }
    var showSelfTest by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        state = withContext(Dispatchers.Default) {
            runCatching { app.androidVault.protection }
                .fold({ VaultState.Ready(it) }, { VaultState.Failed })
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "ML PAPER DIGEST",
                style = DeskTheme.type.kicker,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Digest Desk",
                style = DeskTheme.type.readingDisplay,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = "Your digest, private on this phone.",
                style = DeskTheme.type.readingBody,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = when (val s = state) {
                    VaultState.Opening -> "Opening encrypted storage…"
                    is VaultState.Ready -> "Encrypted storage ready · key in ${s.protection.label()}"
                    VaultState.Failed -> "Encrypted storage could not be opened. Nothing was stored."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (state == VaultState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )

            if (BuildConfig.DEBUG) {
                Spacer(Modifier.height(16.dp))
                if (showSelfTest) {
                    SelfTestScreen(app)
                } else {
                    Button(onClick = { showSelfTest = true }) { Text("Run security self-test") }
                }
            }
        }
    }
}

private fun KeyProtection.label(): String = when (this) {
    KeyProtection.STRONGBOX -> "a secure chip"
    KeyProtection.TRUSTED_ENVIRONMENT -> "secure hardware"
    KeyProtection.SOFTWARE -> "software only"
}
