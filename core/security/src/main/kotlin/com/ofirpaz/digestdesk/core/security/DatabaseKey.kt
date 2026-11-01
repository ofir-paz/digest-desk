package com.ofirpaz.digestdesk.core.security

import java.io.File
import java.security.SecureRandom

/**
 * The passphrase that encrypts the local database.
 *
 * It's 32 random bytes, generated once, sealed with the [Vault] and saved to [file]. The database
 * can only be opened by this app on this device. Put [file] in `noBackupFilesDir`.
 */
public class DatabaseKey(private val file: File, private val vault: Vault) {

    /** Returns the passphrase, creating it on first use. The caller should wipe the array after use. */
    @Synchronized
    public fun passphrase(): ByteArray {
        if (file.exists()) return vault.open(file.readBytes(), PURPOSE)
        val fresh = ByteArray(KEY_BYTES).also { SecureRandom().nextBytes(it) }
        file.parentFile?.mkdirs()
        // Write to a temp file and rename, so a crash never leaves a half-written key.
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(vault.seal(fresh, PURPOSE))
        check(tmp.renameTo(file)) { "Could not save the database key" }
        return fresh
    }

    /** Deletes the key. The database becomes permanently unreadable, which is the point of "wipe". */
    @Synchronized
    public fun destroy() {
        file.delete()
    }

    private companion object {
        const val PURPOSE = "db-passphrase"
        const val KEY_BYTES = 32
    }
}
