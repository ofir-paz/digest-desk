package com.ofirpaz.digestdesk.core.data

import android.content.Context
import androidx.room.Room
import com.ofirpaz.digestdesk.core.data.db.DeskDatabase
import com.ofirpaz.digestdesk.core.data.files.EditionFileStore
import com.ofirpaz.digestdesk.core.data.sync.SyncEngine
import com.ofirpaz.digestdesk.core.security.DatabaseKey
import com.ofirpaz.digestdesk.core.security.PreferenceStore
import com.ofirpaz.digestdesk.core.security.SecretStore
import com.ofirpaz.digestdesk.core.security.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The app's local storage, fully encrypted: an SQLCipher database whose passphrase is sealed by the
 * [Vault], plus encrypted edition files. Open it once and share it.
 */
public class DeskData internal constructor(
    private val context: Context,
    private val db: DeskDatabase,
    private val files: EditionFileStore,
    private val key: DatabaseKey,
    private val secretsFile: File,
    public val editions: EditionRepository,
    /** Encrypted tokens and API keys. */
    public val secrets: SecretStore,
    /** Encrypted personal preferences such as text size. */
    public val preferences: PreferenceStore,
    /** Saved papers, quiz answers, schedule controls and requests, plus what the digest task writes back. */
    public val user: UserData,
    /** Keeps everything in step with the private data repo on GitHub. */
    public val sync: SyncEngine,
) {
    /**
     * Deletes everything: the database, its encryption key and every stored edition. After this the
     * old files could not be read even if a copy existed. Open [DeskData] again for a fresh, empty one.
     */
    public suspend fun wipe() {
        withContext(Dispatchers.IO) {
            db.close()
            context.deleteDatabase(DB_NAME)
            files.deleteAll()
            secrets.clear()
            secretsFile.delete()
            key.destroy()
        }
    }

    public companion object {
        private const val DB_NAME = "desk.db"

        /** Opens (or creates) the encrypted storage. Slow on first run; call it off the main thread. */
        public suspend fun open(context: Context, vault: Vault): DeskData = withContext(Dispatchers.IO) {
            val app = context.applicationContext
            // noBackupFilesDir: never included in any backup or device transfer.
            val key = DatabaseKey(File(app.noBackupFilesDir, "db.key"), vault)
            EncryptedDatabase.load()
            val db = Room.databaseBuilder(app, DeskDatabase::class.java, DB_NAME)
                .openHelperFactory(EncryptedDatabase.factory(key.passphrase()))
                .build()
            val files = EditionFileStore(File(app.noBackupFilesDir, "editions"), vault)
            val secretsFile = File(app.noBackupFilesDir, "secrets.preferences_pb")
            val secrets = SecretStore.create(secretsFile, vault)
            val prefs = PreferenceStore(secrets)
            val editions = EditionRepository(db, files)
            val user = UserData(db)
            editions.userData = user
            DeskData(app, db, files, key, secretsFile, editions, secrets, prefs, user, SyncEngine(db, editions, secrets, prefs))
        }
    }
}
