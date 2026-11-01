package com.ofirpaz.digestdesk.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory

/** Where the master key physically lives. Higher is better. */
public enum class KeyProtection {
    /** A separate secure chip (StrongBox). The strongest option. */
    STRONGBOX,

    /** The phone's trusted execution environment. Normal for modern phones. */
    TRUSTED_ENVIRONMENT,

    /** Software only. Still encrypted, but the key isn't in secure hardware. */
    SOFTWARE,
}

/** A [Vault] backed by the Android Keystore, plus facts about how well the key is protected. */
public class AndroidVault internal constructor(
    public val vault: Vault,
    public val protection: KeyProtection,
) {
    public companion object {
        private const val MASTER_ALIAS = "digestdesk_master_key_v1"
        private const val KEYSET_NAME = "digestdesk_keyset_v1"
        private const val KEYSET_PREFS = "digestdesk_vault_keyset"

        /**
         * Creates (on first run) or opens the vault.
         *
         * Two layers: a non-exportable AES key in the Android Keystore, which encrypts a Tink keyset
         * kept in app-private preferences. The keyset encrypts our data. Neither is ever backed up.
         */
        public fun create(context: Context): AndroidVault {
            AeadConfig.register()
            val protection = ensureMasterKey()
            val keysetHandle = AndroidKeysetManager.Builder()
                .withSharedPref(context.applicationContext, KEYSET_NAME, KEYSET_PREFS)
                .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                .withMasterKeyUri("android-keystore://$MASTER_ALIAS")
                .build()
                .keysetHandle
            val aead = keysetHandle.getPrimitive(RegistryConfiguration.get(), Aead::class.java)
            return AndroidVault(Vault(aead), protection)
        }

        /** Generates the Keystore master key if it's missing, preferring StrongBox, and reports where it ended up. */
        private fun ensureMasterKey(): KeyProtection {
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!keyStore.containsAlias(MASTER_ALIAS)) {
                try {
                    generateKey(strongBox = true)
                } catch (_: StrongBoxUnavailableException) {
                    generateKey(strongBox = false)
                }
            }
            val key = keyStore.getKey(MASTER_ALIAS, null) as SecretKey
            val info = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
                .getKeySpec(key, KeyInfo::class.java) as KeyInfo
            return when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> KeyProtection.STRONGBOX
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> KeyProtection.TRUSTED_ENVIRONMENT
                else -> KeyProtection.SOFTWARE
            }
        }

        private fun generateKey(strongBox: Boolean) {
            val spec = KeyGenParameterSpec.Builder(
                MASTER_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                // No biometric requirement: background sync has to work while the phone is locked.
                .setUserAuthenticationRequired(false)
                .setIsStrongBoxBacked(strongBox)
                .build()
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                .apply { init(spec) }
                .generateKey()
        }
    }
}
