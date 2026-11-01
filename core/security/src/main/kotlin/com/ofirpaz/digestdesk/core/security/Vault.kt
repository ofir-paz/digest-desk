package com.ofirpaz.digestdesk.core.security

import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import java.security.GeneralSecurityException

/** Thrown when a sealed value can't be opened: wrong key, wrong purpose, or tampered data. */
public class VaultException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Encrypts and decrypts small values with AES-256-GCM.
 *
 * Every value is bound to a [purpose] string (for example `"db-passphrase"`). A value sealed for one
 * purpose can't be opened as another, so ciphertexts can't be swapped between slots.
 *
 * On a device, build it with [AndroidVault.create]: the key lives in the Android Keystore and never
 * leaves it. Tests build it with [forTesting].
 */
public class Vault internal constructor(private val aead: Aead) {

    public fun seal(plain: ByteArray, purpose: String): ByteArray =
        aead.encrypt(plain, purpose.toByteArray(Charsets.UTF_8))

    public fun open(sealed: ByteArray, purpose: String): ByteArray = try {
        aead.decrypt(sealed, purpose.toByteArray(Charsets.UTF_8))
    } catch (e: GeneralSecurityException) {
        // Deliberately vague: never say which part failed, and never include the data.
        throw VaultException("Could not open sealed value for '$purpose'", e)
    }

    public fun sealString(plain: String, purpose: String): ByteArray =
        seal(plain.toByteArray(Charsets.UTF_8), purpose)

    public fun openString(sealed: ByteArray, purpose: String): String =
        open(sealed, purpose).toString(Charsets.UTF_8)

    public companion object {
        /** A vault with a throwaway in-memory key. For unit tests only: nothing about it is persistent. */
        public fun forTesting(): Vault {
            AeadConfig.register()
            val handle = KeysetHandle.newBuilder()
                .addEntry(
                    KeysetHandle.generateEntryFromParameters(PredefinedAeadParameters.AES256_GCM)
                        .withRandomId()
                        .makePrimary(),
                )
                .build()
            return Vault(handle.getPrimitive(RegistryConfiguration.get(), Aead::class.java))
        }
    }
}
