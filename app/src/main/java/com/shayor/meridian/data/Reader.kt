package com.shayor.meridian.data

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

@Immutable
data class Block(val kind: Kind, val text: String, val image: String? = null) {
    enum class Kind { Text, Heading, Quote, Point, Picture }
}

/**
 * [blocks] is empty when the page has no readable text. [locked] is set when the publisher says the story is for
 * subscribers; then nothing beyond the summary is shown and the reader is sent to the publisher.
 */
@Immutable
data class Body(val blocks: List<Block>, val locked: Boolean = false, val image: String? = null) {
    val minutes: Int get() = (blocks.sumOf { it.text.split(' ').size } / 220).coerceAtLeast(1)

    /** Whether the text begins with the same words as [summary], which then says nothing new. */
    fun opensWith(summary: String): Boolean {
        fun plain(text: String) = text.filter { it.isLetterOrDigit() }.lowercase().take(50)
        val first = plain(blocks.firstOrNull { it.kind == Block.Kind.Text }?.text ?: return false)
        val said = plain(summary)
        return minOf(first.length, said.length) >= 20 && (first.startsWith(said) || said.startsWith(first))
    }

    fun write(): String = JSONObject().put("locked", locked).put("image", image).put(
        "blocks", JSONArray(blocks.map { JSONObject().put("k", it.kind.name).put("t", it.text).put("i", it.image) }),
    ).toString()

    companion object {
        fun read(text: String): Body {
            val json = JSONObject(text)
            val list = json.getJSONArray("blocks")
            return Body(
                List(list.length()) { i -> list.getJSONObject(i).let { Block(Block.Kind.valueOf(it.getString("k")), it.getString("t"), it.optString("i").ifEmpty { null }) } },
                json.optBoolean("locked"), json.optString("image").ifEmpty { null },
            )
        }
    }
}

/** Finds the article in a page: the element holding the most real paragraphs, without the navigation and promotion around it. */
object Reader {
    private const val NOISE = "script,style,noscript,nav,aside,footer,form,button,iframe,svg,template,header nav,[aria-hidden=true],[hidden],[role=navigation],[role=complementary]"
    private val noisy = Regex("""(^|[-_\s])(related|promo|newsletter|share|social|sidebar|comment|comments|advert|ad|ads|recirc|recommended|subscribe|breadcrumb|cookie|consent|toolbar|byline|tags|most-read|also-read|more-on)([-_\s]|$)""", RegexOption.IGNORE_CASE)
    private val filler = Regex("""^(advertisement|sign up|subscribe|read more|follow us|share this|click here|download our|get the latest|this article was|copyright|©|related:|also read|আরও পড়ুন|আরো পড়ুন)""", RegexOption.IGNORE_CASE)

    fun extract(html: String, url: String): Body {
        val page = Jsoup.parse(html, url)
        val image = page.selectFirst("meta[property=og:image]")?.attr("abs:content")?.ifEmpty { null }
        if (isLocked(page)) return Body(emptyList(), locked = true, image = image)
        val structured = structuredText(page)
        page.select(NOISE).remove()
        page.select("[class],[id]").filter { it.tagName() !in setOf("body", "main", "article", "html") && (noisy.containsMatchIn(it.className()) || noisy.containsMatchIn(it.id())) }
            .forEach { if (it.parent() != null && it.text().length < 1200) it.remove() }

        val scores = HashMap<Element, Double>()
        for (paragraph in page.select("p")) {
            val text = paragraph.text()
            if (text.length < 40 || linkShare(paragraph) > 0.5) continue
            val points = 1 + text.length / 100.0 + text.count { it == ',' || it == '،' || it == '।' }
            var parent = paragraph.parent()
            var share = 1.0
            repeat(4) { // sites wrap paragraphs in several layers, so the points climb further than one level
                parent?.let { scores.merge(it, points * share, Double::plus) }
                share *= 0.62
                parent = parent?.parent()
            }
        }
        val best = scores.maxByOrNull { it.value }?.key
        // A paragraph run split over sections has its better half one level up.
        val root = best?.parent()?.takeIf { up -> scores.getOrDefault(up, 0.0) > scores.getValue(best) * 0.75 } ?: best
        val found = root?.let(::blocks).orEmpty()
        val length = found.sumOf { it.text.length }
        val blocks = if (structured != null && structured.sumOf { it.text.length } > length * 1.5) structured else found
        return Body(if (blocks.sumOf { it.text.length } < 280) emptyList() else blocks, image = image)
    }

    private fun isLocked(page: Document) = page.select("script[type=application/ld+json]").any {
        Regex(""""isAccessibleForFree"\s*:\s*"?false""", RegexOption.IGNORE_CASE).containsMatchIn(it.data())
    }

    /** Many outlets also publish the plain text of the article for search engines. */
    private fun structuredText(page: Document): List<Block>? {
        for (script in page.select("script[type=application/ld+json]")) {
            val data = script.data()
            if ("articleBody" !in data) continue
            val text = runCatching { find(if (data.trimStart().startsWith("[")) JSONArray(data) else JSONObject(data)) }.getOrNull() ?: continue
            val parts = Text.entities(text).split(Regex("\n+")).map { Text.plain(it) }.filter { it.length > 1 && !filler.containsMatchIn(it) }
            return parts.flatMap(::sentences).map { Block(Block.Kind.Text, it) }
        }
        return null
    }

    private fun find(json: Any?): String? = when (json) {
        is JSONObject -> json.optString("articleBody").ifEmpty { null } ?: json.keys().asSequence().firstNotNullOfOrNull { find(json.opt(it)) }
        is JSONArray -> (0 until json.length()).firstNotNullOfOrNull { find(json.opt(it)) }
        else -> null
    }

    /** Some outlets run the whole text together. Paragraphs of a few sentences are easier to read. */
    private fun sentences(text: String): List<String> {
        if (text.length < 900) return listOf(text)
        val out = ArrayList<String>()
        val part = StringBuilder()
        for (sentence in text.split(Regex("""(?<=[.!?।]["”’]?)\s+(?=["“‘]?[\p{Lu}\u0980-\u09FF])"""))) {
            part.append(sentence).append(' ')
            if (part.length > 320) {
                out += part.trim().toString()
                part.clear()
            }
        }
        if (part.isNotBlank()) out += part.trim().toString()
        return out
    }

    private fun blocks(root: Element): List<Block> {
        val out = ArrayList<Block>()
        val pictures = HashSet<String>()
        fun walk(element: Element) {
            for (child in element.children()) when (child.tagName()) {
                "p" -> add(out, Block.Kind.Text, child)
                "h2", "h3", "h4" -> if (child.text().length < 160) add(out, Block.Kind.Heading, child)
                "blockquote" -> add(out, Block.Kind.Quote, child)
                "ul", "ol" -> if (linkShare(child) < 0.4) child.children().forEach { add(out, Block.Kind.Point, it) }
                "figure", "img", "picture" -> picture(child)?.let { (url, caption) -> if (pictures.add(url.substringBefore('?'))) out += Block(Block.Kind.Picture, caption, url) }
                "table", "video", "audio" -> Unit
                else -> if (child.children().isEmpty() && child.tagName() == "div" && child.text().length > 80) add(out, Block.Kind.Text, child) else walk(child)
            }
        }
        walk(root)
        // A heading with nothing under it introduced something that was left out.
        while (out.lastOrNull()?.kind == Block.Kind.Heading) out.removeAt(out.lastIndex)
        return out
    }

    private fun add(out: MutableList<Block>, kind: Block.Kind, element: Element) {
        val text = element.text().replace('\u00A0', ' ').trim()
        if (text.length < 2 || filler.containsMatchIn(text) && text.length < 160) return
        if (text.length < 200 && linkShare(element) > 0.7) return
        if (out.lastOrNull()?.text == text) return
        out += Block(kind, text)
    }

    private fun picture(element: Element): Pair<String, String>? {
        val img = if (element.tagName() == "img") element else element.selectFirst("img") ?: return null
        val set = img.attr("srcset").ifEmpty { element.selectFirst("source[srcset]")?.attr("srcset").orEmpty() }
        val url = largest(set) ?: listOf("data-src", "src").map { img.attr("abs:$it") }.firstOrNull { it.startsWith("http") } ?: return null
        val width = img.attr("width").toIntOrNull()
        if (!url.startsWith("http") || width != null && width < 200 || ".svg" in url || ".gif" in url) return null
        return url to (element.selectFirst("figcaption")?.text()?.trim().orEmpty())
    }

    private fun largest(set: String): String? = set.split(Regex(""",\s+""")).mapNotNull { part ->
        val words = part.trim().split(' ')
        val width = words.getOrNull(1)?.removeSuffix("w")?.toIntOrNull() ?: return@mapNotNull null
        if (words[0].startsWith("http")) words[0] to width else null
    }.filter { it.second <= 1400 }.maxByOrNull { it.second }?.first

    private fun linkShare(element: Element): Double {
        val all = element.text().length
        return if (all == 0) 1.0 else element.select("a").sumOf { it.text().length }.toDouble() / all
    }
}
