package com.ofirpaz.digestdesk.core.security

import java.io.File

/** One line of the on-device security self-test. [detail] never contains secret data. */
public class SelfTestResult(public val name: String, public val passed: Boolean, public val detail: String)

/**
 * Checks, on the real device, the things a JVM unit test can't: that the Keystore works and where the
 * key lives. Shown in debug builds only.
 */
public object VaultSelfTest {

    public suspend fun run(android: AndroidVault, workDir: File): List<SelfTestResult> {
        val vault = android.vault
        val results = mutableListOf<SelfTestResult>()
        fun check(name: String, detail: String = "", block: () -> Boolean) {
            val outcome = runCatching(block)
            results += SelfTestResult(
                name = name,
                passed = outcome.getOrDefault(false),
                detail = outcome.exceptionOrNull()?.let { "error: ${it::class.simpleName}" } ?: detail,
            )
        }

        results += SelfTestResult(
            name = "Master key location",
            passed = android.protection != KeyProtection.SOFTWARE,
            detail = android.protection.name.lowercase().replace('_', ' '),
        )

        check("Seal and open round trip") {
            vault.openString(vault.sealString("hello", "t"), "t") == "hello"
        }
        check("Sealed bytes hide the plaintext") {
            val sealed = vault.sealString("hello-plaintext-marker", "t")
            String(sealed, Charsets.ISO_8859_1).contains("plaintext-marker").not()
        }
        check("Tampered data is rejected") {
            val sealed = vault.sealString("hello", "t")
            sealed[sealed.size - 1] = (sealed[sealed.size - 1].toInt() xor 1).toByte()
            runCatching { vault.open(sealed, "t") }.exceptionOrNull() is VaultException
        }
        check("A value can't be opened for the wrong purpose") {
            val sealed = vault.sealString("hello", "purpose-a")
            runCatching { vault.open(sealed, "purpose-b") }.exceptionOrNull() is VaultException
        }

        val storeFile = File(workDir, "selftest-secrets.preferences_pb")
        val store = SecretStore.create(storeFile, vault)
        val marker = "token-marker-${System.nanoTime()}"
        runCatching {
            store.put("selftest", Secret(marker))
            val back = store.get("selftest")?.reveal()
            results += SelfTestResult("Secret store round trip", back == marker, "")
            val onDisk = String(storeFile.readBytes(), Charsets.ISO_8859_1)
            results += SelfTestResult("Secret is not readable in the file", !onDisk.contains(marker), "")
        }.onFailure {
            results += SelfTestResult("Secret store", false, "error: ${it::class.simpleName}")
        }
        store.clear()

        return results
    }
}
