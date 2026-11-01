package com.ofirpaz.digestdesk.core.data.db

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
    ],
    version = 1,
    exportSchema = true,
)
internal abstract class DeskDatabase : RoomDatabase() {
    abstract fun editions(): EditionDao
    abstract fun reading(): ReadingDao
}
