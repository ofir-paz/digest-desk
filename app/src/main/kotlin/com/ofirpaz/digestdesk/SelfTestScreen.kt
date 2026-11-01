package com.ofirpaz.digestdesk

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ofirpaz.digestdesk.core.data.DatabaseSelfTest
import com.ofirpaz.digestdesk.core.security.SelfTestResult
import com.ofirpaz.digestdesk.core.security.VaultSelfTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Debug builds only. Runs the checks that a JVM unit test can't: the real Keystore, SQLCipher and its
 * full-text search on this device. Results contain names and pass/fail, never data.
 */
@Composable
fun SelfTestScreen(app: DigestDeskApp) {
    var results: List<SelfTestResult>? by remember { mutableStateOf(null) }

    LaunchedEffect(Unit) {
        results = withContext(Dispatchers.Default) {
            val dir = File(app.cacheDir, "selftest").apply { mkdirs() }
            val vault = runCatching { VaultSelfTest.run(app.androidVault, dir) }
                .getOrElse { listOf(SelfTestResult("Vault", false, "error: ${it::class.simpleName}")) }
            vault + DatabaseSelfTest.run(app)
        }
    }

    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
        val list = results
        if (list == null) {
            Text("Running self-test…", style = MaterialTheme.typography.bodyMedium)
        } else {
            val failed = list.count { !it.passed }
            Text(
                text = if (failed == 0) "All ${list.size} checks passed" else "$failed of ${list.size} checks FAILED",
                style = MaterialTheme.typography.titleMedium,
                color = if (failed == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            list.forEach { r ->
                // Icon plus text, never color alone.
                val mark = if (r.passed) "✓ PASS" else "✗ FAIL"
                Text(
                    text = "$mark  ${r.name}" + if (r.detail.isNotEmpty()) " (${r.detail})" else "",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}
