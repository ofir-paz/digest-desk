package com.ofirpaz.digestdesk.core.data

import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * Entry point for the encrypted local database.
 *
 * Usage with Room:
 * ```
 * EncryptedDatabase.load()
 * Room.databaseBuilder(context, DeskDatabase::class.java, "desk.db")
 *     .openHelperFactory(EncryptedDatabase.factory(databaseKey.passphrase()))
 * ```
 * SQLCipher encrypts every page of the file (tables, indexes and the full-text search index).
 */
public object EncryptedDatabase {

    @Volatile
    private var loaded = false

    /** Loads SQLCipher's native library. Safe to call more than once. */
    public fun load() {
        if (loaded) return
        synchronized(this) {
            if (!loaded) {
                System.loadLibrary("sqlcipher")
                loaded = true
            }
        }
    }

    /** An open-helper factory that encrypts with [passphrase]. [load] must have been called first. */
    public fun factory(passphrase: ByteArray): SupportSQLiteOpenHelper.Factory {
        check(loaded) { "Call EncryptedDatabase.load() before opening the database" }
        return SupportOpenHelperFactory(passphrase)
    }
}
