package com.ofirpaz.digestdesk.core.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.ofirpaz.digestdesk.core.security.SelfTestResult
import java.io.File
import java.security.SecureRandom

/**
 * Proves on the real device that the encrypted database works and really is encrypted on disk.
 * It uses a throwaway file with a throwaway key and never touches real data. Debug builds only.
 */
public object DatabaseSelfTest {

    private const val MARKER = "zqxjv-confidential-marker"

    public fun run(context: Context): List<SelfTestResult> {
        val results = mutableListOf<SelfTestResult>()
        fun record(name: String, passed: Boolean, detail: String = "") {
            results += SelfTestResult(name, passed, detail)
        }

        val dir = File(context.cacheDir, "db-selftest").apply { deleteRecursively(); mkdirs() }
        val file = File(dir, "selftest.db")
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }

        try {
            EncryptedDatabase.load()
            record("SQLCipher loads", true)
        } catch (e: Throwable) {
            record("SQLCipher loads", false, "error: ${e::class.simpleName}")
            return results
        }

        try {
            open(context, file, key).use { db ->
                // Same shape as the real search index: a full-text table.
                db.execSQL("CREATE VIRTUAL TABLE doc USING fts4(title, body)")
                db.execSQL("INSERT INTO doc(title, body) VALUES ('Mamba', 'state space $MARKER model')")
                db.execSQL("INSERT INTO doc(title, body) VALUES ('Other', 'something unrelated')")
                db.query("SELECT title FROM doc WHERE doc MATCH 'state'").use { c ->
                    record("Full-text search works", c.count == 1 && c.moveToFirst() && c.getString(0) == "Mamba")
                }
            }
        } catch (e: Throwable) {
            record("Full-text search works", false, "error: ${e::class.simpleName}")
            return results
        }

        val bytes = file.readBytes()
        val header = String(bytes.copyOf(15), Charsets.ISO_8859_1)
        record("File is not a plain SQLite file", !header.startsWith("SQLite format 3"))
        record("Stored text is unreadable on disk", !String(bytes, Charsets.ISO_8859_1).contains(MARKER))

        val wrongKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val rejected = runCatching { open(context, file, wrongKey).use { it.query("SELECT 1 FROM doc").close() } }
        record("Wrong key is rejected", rejected.isFailure)

        val again = runCatching {
            open(context, file, key).use { db ->
                db.query("SELECT count(*) FROM doc").use { it.moveToFirst() && it.getInt(0) == 2 }
            }
        }
        record("Right key reopens it", again.getOrDefault(false))

        dir.deleteRecursively()
        return results
    }

    private fun open(context: Context, file: File, key: ByteArray): SupportSQLiteDatabase {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(file.absolutePath)
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        return EncryptedDatabase.factory(key).create(config).writableDatabase
    }
}
