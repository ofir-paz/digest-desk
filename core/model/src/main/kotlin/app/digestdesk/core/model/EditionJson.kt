package app.digestdesk.core.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The catalog entry written by the digest task: `editions/<id>/edition.json` (docs/04-data-contract.md).
 *
 * Unknown fields are ignored on read, as the contract requires. Fields the app doesn't know yet must
 * still survive when the app rewrites a file it owns; that is handled by keeping the raw JSON of every
 * file (see docs/02), never by re-serialising this class for task-owned files.
 */
@Serializable
public data class EditionJson(
    val schema: Int = 1,
    val id: String,
    /** `"issue"` or `"spotlight"`. */
    val kind: String,
    /** Number within its kind. Issues and Spotlights are numbered separately. */
    val n: Int,
    /** Local date of the edition, `YYYY-MM-DD`. */
    val date: String,
    val title: String,
    val dek: String = "",
    /** The masthead's two reading times, such as `"8 min · 15 min with all deep sections"`. */
    val rt: String = "",
    val file: String = "edition.html",
    val papers: List<PaperJson> = emptyList(),
    val quiz: QuizJson? = null,
    val also: List<String> = emptyList(),
    val dyk: String = "",
    /** `"all"`, or `"me"` for an on-demand edition only the owner received. */
    val audience: String = "all",
    val request: String? = null,
    val createdAt: String? = null,
)

@Serializable
public data class PaperJson(
    val title: String,
    /** Last names only, comma-separated. */
    val authors: String = "",
    val lab: String = "",
    val url: String = "",
    /** The bare arXiv ID, or an empty string. */
    val arxiv: String = "",
    /** `FRESH`, `ACCEPTED` or `FOUNDATIONAL` for papers; `FRESH`, `ANALYSIS` or `BACKGROUND` for articles (contract v1.4). */
    val slot: String = "",
    val field: String = "",
    val venue: String = "",
    /** `deep`, `quick` or `spotlight`. */
    val role: String = "",
)

@Serializable
public data class QuizJson(
    val id: String,
    /** `"mcq"` or `"open"`. */
    val type: String,
    val count: Int = 0,
    val challenge: Boolean = false,
)

/** The one place that decides how contract JSON is read and written. */
public object ContractJson {
    public val reader: Json = Json {
        ignoreUnknownKeys = true
        isLenient = false
        explicitNulls = false
    }

    /** Contract files are UTF-8 with 2-space indent (docs/04, Conventions). */
    public val writer: Json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        prettyPrintIndent = "  "
        encodeDefaults = true
        explicitNulls = true
    }

    public fun parseEdition(text: String): EditionJson = reader.decodeFromString(EditionJson.serializer(), text)
}

public enum class EditionKind(public val wire: String, public val label: String) {
    Issue("issue", "Issue"),
    Spotlight("spotlight", "Spotlight"),
    ;

    public companion object {
        public fun fromWire(value: String): EditionKind? = entries.firstOrNull { it.wire == value }
    }
}

/** The two reading times from an edition's `rt` text. [fullMinutes] is null when only one is given. */
public data class ReadingTime(public val visibleMinutes: Int, public val fullMinutes: Int?) {
    public companion object {
        private val minutes = Regex("""(\d+)\s*min""")

        /** `"8 min · 15 min with all deep sections"` gives 8 and 15. Null if no minutes are found. */
        public fun parse(rt: String): ReadingTime? {
            val found = minutes.findAll(rt).map { it.groupValues[1].toInt() }.toList()
            return when {
                found.isEmpty() -> null
                found.size == 1 -> ReadingTime(found[0], null)
                else -> ReadingTime(found[0], found[1])
            }
        }
    }
}

/**
 * Edition IDs arrive from the cloud and become file names, so they are validated before use: letters,
 * digits, dots, dashes and underscores only, starting with a letter or digit. This rules out `..`,
 * slashes and anything else that could point outside the app's own folder.
 */
public object EditionIds {
    private val valid = Regex("""[A-Za-z0-9][A-Za-z0-9._-]{0,63}""")

    public fun isValid(id: String): Boolean = valid.matches(id)
}
