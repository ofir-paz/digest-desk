package com.ofirpaz.digestdesk.core.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.Base64

/**
 * Key/value storage for tokens and API keys. Names are stored in the clear; every value is
 * encrypted with the [Vault] and bound to its own name.
 */
public class SecretStore(
    private val dataStore: DataStore<Preferences>,
    private val vault: Vault,
) {
    public suspend fun put(name: String, value: Secret) {
        val sealed = vault.sealString(value.reveal(), purpose(name))
        dataStore.edit { it[stringPreferencesKey(name)] = encode(sealed) }
    }

    public suspend fun get(name: String): Secret? = observe(name).first()

    public fun observe(name: String): Flow<Secret?> = dataStore.data.map { prefs ->
        prefs[stringPreferencesKey(name)]?.let { Secret(vault.openString(decode(it), purpose(name))) }
    }

    public suspend fun remove(name: String) {
        dataStore.edit { it.remove(stringPreferencesKey(name)) }
    }

    public suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    public companion object {
        /** [file] should live in `noBackupFilesDir` so it's excluded from any backup. */
        public fun create(file: File, vault: Vault): SecretStore =
            SecretStore(PreferenceDataStoreFactory.create(produceFile = { file }), vault)

        private fun purpose(name: String) = "secret:$name"

        // java.util.Base64 (not android.util.Base64) so the same code runs in plain JVM unit tests.
        private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

        private fun decode(text: String): ByteArray = Base64.getDecoder().decode(text)
    }
}
