package com.ofirpaz.digestdesk.core.data

/**
 * Turns what the user typed into a safe full-text query.
 *
 * Every word becomes a lowercase prefix term, and all words must match ("bits net" finds an edition
 * with a word starting `bits` and a word starting `net`). Everything that is not a letter or digit is
 * dropped, and words are lowercased, because the full-text syntax treats uppercase `AND`, `OR`, `NOT`
 * and `NEAR` and characters like quotes, parentheses and `*` as operators. User text must never be able
 * to act as one.
 */
public object SearchQuery {
    private const val MAX_TERMS = 8
    private val separators = Regex("""[^\p{L}\p{N}]+""")

    /** The match expression, or null if the text has nothing searchable (then no filtering applies). */
    public fun toMatch(input: String): String? {
        val terms = input.lowercase().split(separators).filter { it.isNotEmpty() }.take(MAX_TERMS)
        if (terms.isEmpty()) return null
        return terms.joinToString(" ") { "$it*" }
    }
}
