package com.ofirpaz.digestdesk.core.security

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SecretStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val vault = Vault.forTesting()
    private val token = "github_pat_PRIVATE_TOKEN_MARKER_123456"  // safety:ignore (fake test value)

    private fun file(): File = File(tmp.root, "secrets.preferences_pb")

    @Test
    fun `stores and returns a secret`() = runTest {
        val store = SecretStore.create(file(), vault)
        store.put("github-token", Secret(token))
        assertEquals(token, store.get("github-token")?.reveal())
    }

    @Test
    fun `the token is not readable in the file on disk`() = runTest {
        val store = SecretStore.create(file(), vault)
        store.put("github-token", Secret(token))
        val onDisk = String(file().readBytes(), Charsets.ISO_8859_1)
        assertFalse(onDisk.contains("PRIVATE_TOKEN_MARKER"))
        assertFalse(onDisk.contains("github_pat_"))
    }

    @Test
    fun `missing and removed names return null`() = runTest {
        val store = SecretStore.create(file(), vault)
        assertNull(store.get("nope"))
        store.put("a", Secret("1"))
        store.remove("a")
        assertNull(store.get("a"))
    }

    @Test
    fun `clear removes everything`() = runTest {
        val store = SecretStore.create(file(), vault)
        store.put("a", Secret("1"))
        store.put("b", Secret("2"))
        store.clear()
        assertNull(store.get("a"))
        assertNull(store.get("b"))
    }

    @Test
    fun `a stored value cannot be moved to another name`() = runTest {
        // Simulates someone editing the file: copy the sealed value of "a" under the name "b".
        val dataStore = PreferenceDataStoreFactory.create(produceFile = { file() })
        val store = SecretStore(dataStore, vault)
        store.put("a", Secret("value-a"))

        val sealedA = dataStore.data.first()[stringPreferencesKey("a")]!!
        dataStore.edit { it[stringPreferencesKey("b")] = sealedA }

        assertEquals("value-a", store.get("a")?.reveal())
        val moved = runCatching { store.get("b") }
        assertTrue(moved.exceptionOrNull() is VaultException)
    }
}
