package com.ofirpaz.digestdesk.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
internal interface EditionDao {
    @Query(
        """
        SELECT e.id, e.kind, e.n, e.date, e.title, e.dek, e.visibleMinutes, e.fullMinutes, e.audience,
               e.quizType, COALESCE(r.read, 0) AS read, COALESCE(r.progress, 0) AS progress
        FROM edition e LEFT JOIN reading r ON r.editionId = e.id
        ORDER BY e.date DESC, e.createdAt DESC, e.n DESC
        """,
    )
    fun observeLibrary(): Flow<List<LibraryRow>>

    @Query(
        """
        SELECT e.id, e.kind, e.n, e.date, e.title, e.dek, e.visibleMinutes, e.fullMinutes, e.audience,
               e.quizType, COALESCE(r.read, 0) AS read, COALESCE(r.progress, 0) AS progress
        FROM edition e LEFT JOIN reading r ON r.editionId = e.id
        ORDER BY e.date DESC, e.createdAt DESC, e.n DESC
        """,
    )
    suspend fun libraryRows(): List<LibraryRow>

    @Query("SELECT editionId FROM edition_fts WHERE edition_fts MATCH :match")
    fun observeSearchHits(match: String): Flow<List<String>>

    @Query("SELECT * FROM edition WHERE id = :id")
    suspend fun get(id: String): EditionEntity?

    @Query("SELECT contentHash FROM edition WHERE id = :id")
    suspend fun contentHash(id: String): String?

    @Query("SELECT id FROM edition")
    suspend fun allIds(): List<String>

    @Query("SELECT COUNT(*) FROM edition")
    fun observeCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(edition: EditionEntity)

    @Query("DELETE FROM edition WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM edition")
    suspend fun deleteAll()

    // Children
    @Query("DELETE FROM paper WHERE editionId = :id")
    suspend fun deletePapers(id: String)

    @Query("DELETE FROM quiz_question WHERE editionId = :id")
    suspend fun deleteQuestions(id: String)

    @Query("DELETE FROM outline WHERE editionId = :id")
    suspend fun deleteOutline(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPapers(papers: List<PaperEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQuestions(questions: List<QuestionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOutline(items: List<OutlineEntity>)

    @Query("SELECT * FROM paper WHERE editionId = :id ORDER BY CASE WHEN sectionIndex IS NULL THEN 1 ELSE 0 END, sectionIndex")
    suspend fun papers(id: String): List<PaperEntity>

    @Query("SELECT * FROM quiz_question WHERE editionId = :id")
    suspend fun questions(id: String): List<QuestionEntity>

    @Query("SELECT * FROM outline WHERE editionId = :id ORDER BY position")
    suspend fun outline(id: String): List<OutlineEntity>

    // Search index
    @Query("DELETE FROM edition_fts WHERE editionId = :id")
    suspend fun deleteSearch(id: String)

    @Query("DELETE FROM edition_fts")
    suspend fun deleteAllSearch()

    @Insert
    suspend fun insertSearch(row: EditionFts)
}

@Dao
internal interface ReadingDao {
    @Query("SELECT * FROM reading WHERE editionId = :id")
    suspend fun get(id: String): ReadingEntity?

    @Query("SELECT * FROM reading ORDER BY editionId")
    suspend fun all(): List<ReadingEntity>

    @Query("SELECT * FROM reading WHERE editionId = :id")
    fun observe(id: String): Flow<ReadingEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(reading: ReadingEntity)

    @Query("DELETE FROM reading")
    suspend fun deleteAll()
}
