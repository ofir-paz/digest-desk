package com.ofirpaz.digestdesk.core.model

/** Everything the app learns about an edition when it imports `edition.json` plus `edition.html`. */
public data class ParsedEdition(
    public val meta: EditionJson,
    public val kind: EditionKind,
    public val readingTime: ReadingTime?,
    public val papers: List<ParsedPaper>,
    public val questions: List<ParsedQuestion>,
    public val outline: List<OutlineItem>,
    /** How many reading blocks the edition has. The reader numbers blocks with the same rule (`data-b`). */
    public val blockCount: Int,
    /** The edition's visible text without math graphics, for offline search. */
    public val bodyText: String,
    /** Problems that did not stop the import, for the log. Never contains edition text. */
    public val warnings: List<String>,
)

/** How a paper in the HTML was tied to the catalog entry (docs/04, "Mapping papers to sections"). */
public enum class PaperMatch { Arxiv, Url, Title, SectionOnly, CatalogOnly }

public data class ParsedPaper(
    /** `arxiv:<id>` or `web:<slug>`. */
    public val key: String,
    public val paper: PaperJson,
    public val match: PaperMatch,
    /** Position of the section in the document, or null for a catalog paper that has no section. */
    public val sectionIndex: Int?,
    /** Reading-block index of the section's first block, for "jump to this paper". Null with no section. */
    public val blockIndex: Int?,
)

public enum class QuestionKind { Open, Challenge, Mcq }

public data class McqOption(public val letter: String, public val html: String, public val text: String)

public data class ParsedQuestion(
    public val quizId: String,
    /** `"1"`, `"2"`, … for numbered questions, or `"challenge"`. These are the keys used in `user/quiz/<id>.json`. */
    public val number: String,
    public val kind: QuestionKind,
    public val stemHtml: String,
    public val stemText: String,
    public val options: List<McqOption> = emptyList(),
    /** The correct letter, for multiple choice. */
    public val answer: String? = null,
    /** What the question tests; feeds the weak-concepts list. */
    public val concept: String? = null,
    public val whyHtml: String? = null,
)

public enum class OutlineKind { Overview, Deep, QuickTakes, AlsoMajor, Calendar, DidYouKnow, Quiz, Other }

public data class OutlineItem(
    public val title: String,
    public val kind: OutlineKind,
    /** Reading-block index of the heading, for "jump to section". */
    public val blockIndex: Int,
)

/** The result of importing one edition. A failure keeps the previous copy of the edition, if any. */
public sealed interface ParseResult {
    public data class Success(public val edition: ParsedEdition) : ParseResult
    public data class Failure(public val reason: String) : ParseResult
}
