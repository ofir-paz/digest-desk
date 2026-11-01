package com.ofirpaz.digestdesk.core.data.importer

import com.ofirpaz.digestdesk.core.model.ContractJson
import com.ofirpaz.digestdesk.core.model.EditionIds
import com.ofirpaz.digestdesk.core.model.EditionJson
import com.ofirpaz.digestdesk.core.model.EditionKind
import com.ofirpaz.digestdesk.core.model.McqOption
import com.ofirpaz.digestdesk.core.model.OutlineItem
import com.ofirpaz.digestdesk.core.model.OutlineKind
import com.ofirpaz.digestdesk.core.model.PaperJson
import com.ofirpaz.digestdesk.core.model.PaperKey
import com.ofirpaz.digestdesk.core.model.PaperMatch
import com.ofirpaz.digestdesk.core.model.ParseResult
import com.ofirpaz.digestdesk.core.model.ParsedEdition
import com.ofirpaz.digestdesk.core.model.ParsedPaper
import com.ofirpaz.digestdesk.core.model.ParsedQuestion
import com.ofirpaz.digestdesk.core.model.QuestionKind
import com.ofirpaz.digestdesk.core.model.ReadingTime
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Reads an edition (`edition.json` plus the `edition.html` fragment, docs/04) into structured data.
 *
 * The HTML is never modified or re-saved. The reader shows the original; this only extracts papers,
 * quiz questions, an outline and search text from it.
 */
public object EditionParser {

    /**
     * Which elements count as reading blocks, in document order. The reader's JavaScript runs the same
     * selector to give each one a `data-b` index, and reading positions are stored as those indexes, so
     * the two must always agree. Taken from the web Desk (`blocks = $$(…)` in reference/web-desk/app.js).
     *
     * Checked against real Chromium on all five real editions plus the synthetic ones: same count and
     * the same elements in the same order. Two things the reader must respect:
     * - chart `<script>` elements directly under `.wrap` are counted as blocks, so the reader must
     *   number blocks before removing or replacing any script;
     * - the numbering must run on the original HTML, before any helper (bolding, rulers) edits it.
     */
    public const val BLOCK_SELECTOR: String =
        ".wrap > :not(section):not(details):not(.quick):not(.quiz):not(.mcq):not(.tldr):not(.ul):not(.ol), " +
            ".wrap > section > :not(details), " +
            ".wrap details > :not(summary):not(.ul):not(.ol), " +
            ".wrap details > summary, " +
            ".wrap .quick > *, " +
            ".wrap .tldr li, " +
            ".wrap .ul > li, " +
            ".wrap .ol > li, " +
            ".wrap .quiz > :not(.ol), " +
            ".wrap .mcq > :not(.mcq-q), " +
            ".wrap .mcq-q"

    public fun parse(editionJson: String, editionHtml: String): ParseResult {
        val meta = try {
            ContractJson.parseEdition(editionJson)
        } catch (e: Exception) {
            return ParseResult.Failure("edition.json is not valid: ${e::class.simpleName}")
        }
        if (!EditionIds.isValid(meta.id)) return ParseResult.Failure("Invalid edition id")
        val kind = EditionKind.fromWire(meta.kind)
            ?: return ParseResult.Failure("Unknown edition kind '${meta.kind}'")
        return parse(meta, kind, editionHtml)
    }

    public fun parse(meta: EditionJson, kind: EditionKind, editionHtml: String): ParseResult {
        val doc = Jsoup.parseBodyFragment(editionHtml)
        doc.outputSettings().prettyPrint(false)
        val wrap = doc.selectFirst(".wrap")
            ?: return ParseResult.Failure("The edition has no content (no .wrap element)")

        val warnings = mutableListOf<String>()
        val blocks = doc.select(BLOCK_SELECTOR)
        val blockIndex = HashMap<Element, Int>(blocks.size * 2)
        blocks.forEachIndexed { i, el -> blockIndex[el] = i }

        val papers = mapPapers(wrap, meta, blockIndex, warnings)
        val questions = parseQuestions(wrap, meta, warnings)
        val outline = buildOutline(wrap, blockIndex)

        return ParseResult.Success(
            ParsedEdition(
                meta = meta,
                kind = kind,
                readingTime = ReadingTime.parse(meta.rt),
                papers = papers,
                questions = questions,
                outline = outline,
                blockCount = blocks.size,
                bodyText = searchText(doc),
                warnings = warnings,
            ),
        )
    }

    // ---- Papers -------------------------------------------------------------------------------

    /**
     * Ties each deep-dive and quick-take section to a catalog paper (docs/04, "Mapping papers to
     * sections", ported from `enhance()` in the web Desk). Catalog papers with no section are kept too.
     */
    private fun mapPapers(
        wrap: Element,
        meta: EditionJson,
        blockIndex: Map<Element, Int>,
        warnings: MutableList<String>,
    ): List<ParsedPaper> {
        val result = mutableListOf<ParsedPaper>()
        val used = mutableSetOf<PaperJson>()
        val sections = wrap.select("section.deep, .quick")

        sections.forEachIndexed { sectionIndex, sec ->
            val isDeep = sec.hasClass("deep")
            val heading = sec.selectFirst(if (isDeep) "h2.h2" else "h3.h3") ?: return@forEachIndexed
            val href = sec.selectFirst(".meta a[href]")?.attr("href").orEmpty()
            val arxiv = PaperKey.arxivFrom(href)
            val title = PaperKey.stripNumbering(heading.text())

            var match = PaperMatch.SectionOnly
            var paper: PaperJson? = meta.papers.firstOrNull { p ->
                (arxiv.isNotEmpty() && p.arxiv == arxiv) ||
                    (href.isNotEmpty() && p.url.isNotEmpty() && p.url.removeSuffix("/") == href.removeSuffix("/"))
            }?.also { match = if (arxiv.isNotEmpty() && it.arxiv == arxiv) PaperMatch.Arxiv else PaperMatch.Url }

            if (paper == null) {
                val wanted = PaperKey.normalizeTitle(title)
                paper = meta.papers.firstOrNull { p ->
                    val candidate = PaperKey.normalizeTitle(p.title)
                    candidate.isNotEmpty() && (candidate == wanted || wanted.startsWith(candidate))
                }?.also { match = PaperMatch.Title }
            }
            if (paper == null) {
                // Not in the catalog: build one from the section itself, as the web Desk did.
                val metaText = sec.selectFirst(".meta")?.text().orEmpty()
                paper = PaperJson(
                    title = title,
                    url = href,
                    arxiv = arxiv,
                    slot = Regex("""\[(FRESH|ACCEPTED|FOUNDATIONAL)]""").find(metaText)?.groupValues?.get(1).orEmpty(),
                    field = metaText.split('·').getOrNull(1)?.trim().orEmpty(),
                    role = if (isDeep) "deep" else "quick",
                )
                warnings += "Section ${sectionIndex + 1} has no matching catalog paper; built one from the section"
            }
            used += paper

            val firstBlock = sec.allElements.firstNotNullOfOrNull { blockIndex[it] }
            result += ParsedPaper(
                key = PaperKey.of(paper.arxiv, paper.url, paper.title),
                paper = paper,
                match = match,
                sectionIndex = sectionIndex,
                blockIndex = firstBlock,
            )
        }

        meta.papers.filter { it !in used }.forEach { p ->
            result += ParsedPaper(
                key = PaperKey.of(p.arxiv, p.url, p.title),
                paper = p,
                match = PaperMatch.CatalogOnly,
                sectionIndex = null,
                blockIndex = null,
            )
        }
        return result
    }

    // ---- Quizzes ------------------------------------------------------------------------------

    private fun parseQuestions(wrap: Element, meta: EditionJson, warnings: MutableList<String>): List<ParsedQuestion> {
        val mcq = wrap.selectFirst(".mcq")
        if (mcq != null) return parseMcq(mcq, meta, warnings)
        val open = wrap.selectFirst(".quiz")
        if (open != null) return parseOpen(open, meta, warnings)
        if (meta.quiz != null) warnings += "The catalog lists a quiz but the page has none"
        return emptyList()
    }

    private fun parseOpen(quiz: Element, meta: EditionJson, warnings: MutableList<String>): List<ParsedQuestion> {
        val quizId = meta.quiz?.id.orEmpty()
        val out = mutableListOf<ParsedQuestion>()
        quiz.select("li.qi").forEachIndexed { i, li ->
            out += ParsedQuestion(quizId, (i + 1).toString(), QuestionKind.Open, li.html().trim(), li.text().trim())
        }
        // The optional challenge is the first <details> in the quiz; its paragraph is the question.
        val challenge = quiz.selectFirst("details")
        if (challenge != null) {
            val body = challenge.clone().also { it.select("summary").remove() }
            out += ParsedQuestion(quizId, "challenge", QuestionKind.Challenge, body.html().trim(), body.text().trim())
        }
        val numbered = out.count { it.kind == QuestionKind.Open }
        meta.quiz?.let { q ->
            if (q.count != numbered) warnings += "Catalog says ${q.count} questions but the page has $numbered"
            if (q.challenge != (challenge != null)) warnings += "Catalog and page disagree about the challenge question"
        }
        return out
    }

    private fun parseMcq(mcq: Element, meta: EditionJson, warnings: MutableList<String>): List<ParsedQuestion> {
        val quizId = mcq.attr("data-quiz").ifEmpty { meta.quiz?.id.orEmpty() }
        val out = mutableListOf<ParsedQuestion>()
        mcq.select(".mcq-q").forEachIndexed { i, q ->
            val stem = q.selectFirst(".mcq-stem")?.clone()
            val number = stem?.selectFirst("span.n")?.text()?.trim().orEmpty().ifEmpty { (i + 1).toString() }
            stem?.select("span.n")?.remove()

            val options = q.select(".mcq-opt").map { button ->
                val label = button.selectFirst("span:not(.k)")
                McqOption(button.attr("data-k"), label?.html()?.trim().orEmpty(), label?.text()?.trim().orEmpty())
            }
            val answer = q.attr("data-answer").ifEmpty { null }
            if (options.size != 4) warnings += "Question $number has ${options.size} options, expected 4"
            if (answer == null || options.none { it.letter == answer }) {
                warnings += "Question $number has no valid correct answer"
            }
            val why = q.selectFirst(".mcq-why")?.clone()?.also { it.select("b").firstOrNull()?.remove() }

            out += ParsedQuestion(
                quizId = quizId,
                number = number,
                kind = QuestionKind.Mcq,
                stemHtml = stem?.html()?.trim().orEmpty(),
                stemText = stem?.text()?.trim().orEmpty(),
                options = options,
                answer = answer,
                concept = q.attr("data-concept").ifEmpty { null },
                whyHtml = why?.html()?.trim(),
            )
        }
        meta.quiz?.let { if (it.count != out.size) warnings += "Catalog says ${it.count} questions but the page has ${out.size}" }
        return out
    }

    // ---- Outline and search text --------------------------------------------------------------

    private fun buildOutline(wrap: Element, blockIndex: Map<Element, Int>): List<OutlineItem> {
        val items = mutableListOf<OutlineItem>()
        val firstBlock = blockIndex.values.minOrNull() ?: return items
        val masthead = wrap.selectFirst("header.mast h1")?.text()?.trim().orEmpty()
        items += OutlineItem(masthead.ifEmpty { "Overview" }, OutlineKind.Overview, firstBlock)

        wrap.select("h2.h2").forEach { h ->
            val index = blockIndex[h] ?: return@forEach
            val title = h.text().trim()
            val kind = when {
                h.parents().any { it.hasClass("mcq") || it.hasClass("quiz") } -> OutlineKind.Quiz
                h.parent()?.let { it.tagName() == "section" && it.hasClass("deep") } == true -> OutlineKind.Deep
                title.startsWith("Quick takes", ignoreCase = true) -> OutlineKind.QuickTakes
                title.startsWith("Also major", ignoreCase = true) -> OutlineKind.AlsoMajor
                title.startsWith("On the calendar", ignoreCase = true) -> OutlineKind.Calendar
                title.startsWith("Did you know", ignoreCase = true) -> OutlineKind.DidYouKnow
                else -> OutlineKind.Other
            }
            items += OutlineItem(PaperKey.stripNumbering(title), kind, index)
        }
        return items
    }

    /** All visible text, minus math graphics, scripts and styles. Used for offline full-text search. */
    private fun searchText(doc: Document): String {
        val copy = doc.body().clone()
        copy.select("svg, script, style, .save-btn, .mcq-opt .k").remove()
        return copy.text().replace(Regex("""\s+"""), " ").trim()
    }
}
