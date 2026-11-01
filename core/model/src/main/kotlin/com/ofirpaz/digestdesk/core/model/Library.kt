package com.ofirpaz.digestdesk.core.model

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Which editions the library shows. "Quiz to do" joins this list when quizzes arrive in Phase 4. */
public enum class LibraryFilter(public val label: String) {
    All("All"),
    Unread("Unread"),
    Issues("Issues"),
    Spotlights("Spotlights"),
    QuizToDo("Quiz to do"),
}

/** One edition as the library list shows it. */
public data class LibraryEdition(
    public val id: String,
    public val kind: EditionKind,
    public val number: Int,
    /** Local date, `YYYY-MM-DD`. */
    public val date: String,
    public val title: String,
    public val dek: String,
    public val visibleMinutes: Int?,
    public val fullMinutes: Int?,
    public val read: Boolean,
    /** How far through the edition the reader got, from 0.0 to 1.0. */
    public val progress: Float,
    /** `"mcq"`, `"open"`, or null when the edition has no quiz. */
    public val quizType: String?,
    /** `"all"` or `"me"`. */
    public val audience: String,
) {
    /** For example `Issue 5`. */
    public val label: String get() = "${kind.label} $number"

    /** The small-caps line above a title, for example `ISSUE 5 · THU 29 OCT`. */
    public val kicker: String get() = "${label.uppercase()} · ${LibraryGrouping.dayLabel(date)}"

    /** `2026-10` for grouping by month. */
    public val monthKey: String get() = date.take(7)
}

/** A month heading and its editions, newest first. */
public data class LibraryMonth(public val key: String, public val title: String, public val editions: List<LibraryEdition>)

public object LibraryGrouping {
    /** Groups an already-sorted (newest first) list by month, keeping the order. */
    public fun byMonth(editions: List<LibraryEdition>, locale: Locale = Locale.ENGLISH): List<LibraryMonth> =
        editions.groupBy { it.monthKey }.map { (key, items) -> LibraryMonth(key, monthTitle(key, locale), items) }

    /** `2026-10-29` becomes `THU 29 OCT`. Falls back to the date itself for anything unexpected. */
    public fun dayLabel(date: String, locale: Locale = Locale.ENGLISH): String = try {
        val d = LocalDate.parse(date)
        "${d.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)} ${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.SHORT, locale)}"
            .uppercase(locale)
    } catch (_: Exception) {
        date
    }

    /** `2026-10` becomes `October 2026`. Falls back to the key itself for anything unexpected. */
    public fun monthTitle(key: String, locale: Locale = Locale.ENGLISH): String = try {
        val (year, month) = key.split('-').map { it.toInt() }
        LocalDate.of(year, month, 1).month.getDisplayName(TextStyle.FULL, locale) + " " + year
    } catch (_: Exception) {
        key
    }
}

/** What the reader and the outline need to know about an edition (the HTML itself is stored separately). */
public data class EditionDetail(
    public val meta: EditionJson,
    public val kind: EditionKind,
    public val papers: List<ParsedPaper>,
    public val outline: List<OutlineItem>,
    public val blockCount: Int,
    public val questions: List<ParsedQuestion>,
)

/** Where the reader stopped in an edition, and whether it counts as read. */
public data class ReadingState(
    public val read: Boolean,
    /** 0.0 at the top to 1.0 at the end. */
    public val progress: Float,
    /** The reading block that was first on screen, or null if the edition was never opened. */
    public val anchorBlock: Int?,
    /** Where that block's top edge was, in pixels from the top of the screen (negative: partly scrolled off). */
    public val anchorOffset: Float?,
) {
    public companion object {
        /** Passing this far through an edition marks it read (docs/01-product-brief.md, F2). */
        public const val READ_THRESHOLD: Float = 0.93f
    }
}

/** The editions on either side of one, in library order (newest first). */
public data class Neighbours(public val older: LibraryEdition?, public val newer: LibraryEdition?)

/** One edition's reading state as stored and exported (docs/04: `user/reading/<edition-id>.json`). */
public data class ReadingRecord(
    public val editionId: String,
    public val read: Boolean,
    public val readAt: String?,
    public val progress: Float,
    public val anchorBlock: Int?,
    public val anchorOffset: Float?,
    /** UTC ISO-8601. The newer record wins when importing. */
    public val updatedAt: String,
)
