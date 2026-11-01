package com.ofirpaz.digestdesk.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey

/** One imported edition. Children (papers, questions, outline) are deleted with it. */
@Entity(tableName = "edition")
internal data class EditionEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val n: Int,
    val date: String,
    val title: String,
    val dek: String,
    val rtText: String,
    val visibleMinutes: Int?,
    val fullMinutes: Int?,
    val audience: String,
    val request: String?,
    val createdAt: String?,
    val quizId: String?,
    val quizType: String?,
    val quizCount: Int,
    val blockCount: Int,
    /** SHA-256 of edition.json plus edition.html. Equal hash means nothing to re-import. */
    val contentHash: String,
    /** edition.json exactly as received, so fields this app doesn't know yet are never lost. */
    val rawJson: String,
    val importedAt: Long,
    /** Import warnings, one per line. Never contains edition text. */
    val warnings: String,
)

@Entity(
    tableName = "paper",
    primaryKeys = ["editionId", "key"],
    foreignKeys = [ForeignKey(EditionEntity::class, ["id"], ["editionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("editionId")],
)
internal data class PaperEntity(
    val editionId: String,
    val key: String,
    val title: String,
    val authors: String,
    val lab: String,
    val url: String,
    val arxiv: String,
    val slot: String,
    val field: String,
    val venue: String,
    val role: String,
    val match: String,
    val sectionIndex: Int?,
    val blockIndex: Int?,
)

@Entity(
    tableName = "quiz_question",
    primaryKeys = ["editionId", "quizId", "number"],
    foreignKeys = [ForeignKey(EditionEntity::class, ["id"], ["editionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("editionId")],
)
internal data class QuestionEntity(
    val editionId: String,
    val quizId: String,
    val number: String,
    val kind: String,
    val stemHtml: String,
    val stemText: String,
    /** Multiple-choice options as JSON, or an empty string. */
    val optionsJson: String,
    val answer: String?,
    val concept: String?,
    val whyHtml: String?,
)

@Entity(
    tableName = "outline",
    primaryKeys = ["editionId", "position"],
    foreignKeys = [ForeignKey(EditionEntity::class, ["id"], ["editionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("editionId")],
)
internal data class OutlineEntity(
    val editionId: String,
    val position: Int,
    val title: String,
    val kind: String,
    val blockIndex: Int,
)

/**
 * Reading state. Deliberately has no foreign key to [EditionEntity]: re-importing an edition (a new
 * version of the same id) must never erase what the user has read or where they stopped.
 */
@Entity(tableName = "reading")
internal data class ReadingEntity(
    @PrimaryKey val editionId: String,
    val read: Boolean,
    val readAt: String?,
    /** 0.0 to 1.0 */
    val progress: Float,
    val anchorBlock: Int?,
    val anchorOffset: Float?,
    val updatedAt: String,
)

/**
 * The full-text search index. Words are matched case-insensitively and without accents
 * (`unicode61`). It holds the title, summary, paper titles and authors, and the whole body text.
 */
@Fts4(tokenizer = FtsOptions.TOKENIZER_UNICODE61, notIndexed = ["editionId"])
@Entity(tableName = "edition_fts")
internal data class EditionFts(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "rowid")
    val rowId: Int = 0,
    val editionId: String,
    val title: String,
    val dek: String,
    val papers: String,
    val body: String,
)

/** A row of the library list: an edition joined with its reading state. */
internal data class LibraryRow(
    val id: String,
    val kind: String,
    val n: Int,
    val date: String,
    val title: String,
    val dek: String,
    val visibleMinutes: Int?,
    val fullMinutes: Int?,
    val audience: String,
    val quizType: String?,
    val read: Boolean,
    val progress: Float,
)

/**
 * One file of the data repo that the app holds as JSON (everything except edition pages): task-written
 * status and feedback, and the app's own files under `user/`. [sha] is the git blob sha last seen on (or
 * pushed to) GitHub, or null for a local change not yet pushed. Edition files are indexed here too, with
 * [content] null, so a pull knows what it already has.
 */
@Entity(tableName = "repo_file")
internal data class RepoFileEntity(
    @PrimaryKey val path: String,
    val sha: String?,
    val content: String?,
)

/** A local change to an app-owned file waiting to be pushed. [content] null means delete the file. */
@Entity(tableName = "outbox")
internal data class OutboxEntity(
    @PrimaryKey val path: String,
    val content: String?,
    val updatedAt: Long,
)

internal data class PaperRow(
    @androidx.room.Embedded val paper: PaperEntity,
    val editionKind: String,
    val editionN: Int,
    val editionDate: String,
    val editionTitle: String,
)

internal data class QuizRow(
    val id: String,
    val kind: String,
    val n: Int,
    val date: String,
    val title: String,
    val quizId: String,
    val quizType: String,
    val quizCount: Int,
)
