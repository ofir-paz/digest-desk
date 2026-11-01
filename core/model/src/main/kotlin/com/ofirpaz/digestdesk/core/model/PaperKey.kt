package com.ofirpaz.digestdesk.core.model

/**
 * Paper identity rules, ported from the web Desk (`pkey`, `arxivFrom`, `normT` in
 * reference/web-desk/app.js) and fixed by docs/04-data-contract.md. The digest task uses the same
 * rules, so do not change them.
 */
public object PaperKey {
    private val arxivUrl = Regex("""arxiv\.org/(?:abs|pdf)/([0-9]{4}\.[0-9]{4,5})""", RegexOption.IGNORE_CASE)
    private val nonKeyChars = Regex("""[^A-Za-z0-9._~-]+""")
    private val edgeDashesAndDots = Regex("""^[-.]+|[-.]+$""")
    private val nonAlnum = Regex("""[^a-z0-9]+""")
    private val leadingNumber = Regex("""^\s*\d+\.\s*""")

    /** The bare arXiv ID in [url], or an empty string. */
    public fun arxivFrom(url: String?): String = arxivUrl.find(url.orEmpty())?.groupValues?.get(1).orEmpty()

    /** `arxiv:<id>` for arXiv papers, otherwise `web:<slug>`. */
    public fun of(arxiv: String, url: String, title: String): String {
        if (arxiv.isNotEmpty()) return "arxiv:$arxiv"
        val source = url.ifEmpty { title }.ifEmpty { "paper" }
        val slug = source
            .replace(Regex("""^https?://"""), "")
            .replace(nonKeyChars, "-")
            .replace(edgeDashesAndDots, "")
            .take(120)
        return "web:" + slug.ifEmpty { "paper" }
    }

    /** The file name stem for `user/saved/<key>.json`: first `:` becomes `-`, every `/` becomes `_`. */
    public fun fileKey(pid: String): String = pid.replaceFirst(':', '-').replace('/', '_')

    /** Lowercase, with every run of non-alphanumerics collapsed to one space. For fuzzy title matching. */
    public fun normalizeTitle(text: String): String = text.lowercase().replace(nonAlnum, " ").trim()

    /** A section title without its leading `"1. "` numbering. */
    public fun stripNumbering(title: String): String = title.replace(leadingNumber, "").trim()
}
