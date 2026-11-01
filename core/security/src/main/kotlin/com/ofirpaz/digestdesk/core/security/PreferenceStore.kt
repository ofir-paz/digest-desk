package com.ofirpaz.digestdesk.core.security

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Small personal preferences (text size, theme, reading helpers), encrypted like everything else.
 * They are not secrets, but they are personal, so they never sit on disk in the clear.
 */
public class PreferenceStore(private val store: SecretStore) {
    public fun observeFloat(name: String): Flow<Float?> = store.observe(key(name)).map { it?.reveal()?.toFloatOrNull() }

    public suspend fun putFloat(name: String, value: Float): Unit = store.put(key(name), Secret(value.toString()))

    public fun observeString(name: String): Flow<String?> = store.observe(key(name)).map { it?.reveal() }

    public suspend fun putString(name: String, value: String): Unit = store.put(key(name), Secret(value))

    public suspend fun remove(name: String): Unit = store.remove(key(name))

    private fun key(name: String) = "pref:$name"
}
