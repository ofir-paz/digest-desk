package com.ofirpaz.digestdesk.core.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * The local database. Schema version 1 is exported to `core/data/schemas/` so migrations can be tested
 * from it onward. In the app it is opened through SQLCipher (see [com.ofirpaz.digestdesk.core.data.DeskData]).
 */
@Database(
    entities = [
        EditionEntity::class,
        PaperEntity::class,
        QuestionEntity::class,
        OutlineEntity::class,
        ReadingEntity::class,
        EditionFts::class,
        RepoFileEntity::class,
        OutboxEntity::class,
    ],
    version = 2,
    exportSchema = true,
    // Version 2 adds the sync tables. Existing editions and reading state are kept.
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
internal abstract class DeskDatabase : RoomDatabase() {
    abstract fun editions(): EditionDao
    abstract fun reading(): ReadingDao
    abstract fun repo(): RepoDao
}
