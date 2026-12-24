package com.shayor.meridian.data

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Reads RSS 2.0, RSS 1.0 and Atom in one pass, without building a tree. */
object FeedParser {
    private val factory by lazy { XmlPullParserFactory.newInstance() }

    /** What a feed says about itself, used when the reader adds one by hand. */
    class Result(val title: String, val stories: List<Story>)

    fun parse(input: InputStream, source: Source, topic: Topic, now: Long): Result {
        val xml = factory.newPullParser()
        runCatching { xml.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true) }
        xml.setInput(input, null)
        val stories = ArrayList<Story>()
        var title = ""
        try {
            while (true) {
                when (xml.next()) {
                    XmlPullParser.END_DOCUMENT -> break
                    XmlPullParser.START_TAG -> when (xml.name) {
                        "item", "entry" -> read(xml, source, topic, now)?.let(stories::add)
                        "title" -> if (title.isEmpty()) title = Text.plain(content(xml))
                    }
                }
            }
        } catch (e: Exception) {
            // A feed that breaks halfway is still worth what came before the break.
            if (stories.isEmpty()) throw e
        }
        return Result(title, stories)
    }

    private fun read(xml: XmlPullParser, source: Source, topic: Topic, now: Long): Story? {
        val depth = xml.depth
        var title = ""
        var link = ""
        var guid = ""
        var summary = ""
        var body = ""
        var date: Long? = null
        var updated: Long? = null
        var author: String? = null
        var image: String? = null
        var imageWidth = -1

        fun offer(url: String?, width: Int) {
            if (url.isNullOrBlank() || !url.startsWith("http") && !url.startsWith("//")) return
            if (width > imageWidth) {
                image = url
                imageWidth = width
            }
        }

        while (true) {
            val event = xml.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && xml.depth == depth) break
            if (event != XmlPullParser.START_TAG) continue
            when (xml.name) {
                "title" -> title = content(xml)
                "link" -> {
                    val href = xml.getAttributeValue(null, "href")
                    if (href == null) link = content(xml).trim()
                    else if (link.isEmpty() || xml.getAttributeValue(null, "rel").let { it == null || it == "alternate" }) link = href
                }
                "guid", "id" -> guid = content(xml).trim()
                "description", "summary" -> summary = content(xml)
                "content:encoded", "content" -> body = content(xml)
                "pubDate", "published", "dc:date" -> date = Dates.parse(content(xml)) ?: date
                "updated", "atom:updated" -> updated = Dates.parse(content(xml))
                "dc:creator", "author", "atom:author" -> author = person(xml) ?: author
                "media:content" -> {
                    val type = xml.getAttributeValue(null, "type")
                    val medium = xml.getAttributeValue(null, "medium")
                    if (medium == "image" || type?.startsWith("image") == true || medium == null && type == null)
                        offer(xml.getAttributeValue(null, "url"), xml.getAttributeValue(null, "width")?.toFloatOrNull()?.toInt() ?: 1)
                }
                "media:thumbnail" -> offer(xml.getAttributeValue(null, "url"), xml.getAttributeValue(null, "width")?.toFloatOrNull()?.toInt() ?: 0)
                "enclosure" -> if (xml.getAttributeValue(null, "type")?.startsWith("image") == true) offer(xml.getAttributeValue(null, "url"), 1)
                "image", "coverImages" -> offer(content(xml).trim(), 0)
            }
        }
        if (link.isEmpty() && guid.startsWith("http")) link = guid
        val headline = Text.plain(title)
        if (headline.length < 4 || !link.startsWith("http")) return null
        if (image == null) offer(Text.firstImage(body) ?: Text.firstImage(summary), 0)
        val url = Text.cleanLink(Text.entities(link))
        return Story(
            url = url,
            title = Breaking.strip(headline),
            summary = Text.shorten(Text.plain(summary.ifBlank { body }), 420).takeIf { it != headline }.orEmpty(),
            image = image?.let(Text::betterImage),
            source = source.id,
            topic = Catalog.topicOf(url, topic),
            // Clocks at some outlets run ahead, and a story can't be from the future.
            time = (date ?: updated ?: now).coerceAtMost(now),
            author = author?.let(Text::plain)?.takeIf { it.isNotBlank() && it.length < 80 },
            lang = source.lang,
            breaking = Breaking.isBreaking(headline),
        )
    }

    /** The text of the current element and everything in it. */
    private fun content(xml: XmlPullParser): String {
        val depth = xml.depth
        val out = StringBuilder()
        while (true) {
            when (xml.next()) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> xml.text?.let(out::append)
                XmlPullParser.END_TAG -> if (xml.depth == depth) break
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return out.toString()
    }

    /** RSS writes the name directly; Atom wraps it in a name element beside links we don't want. */
    private fun person(xml: XmlPullParser): String? {
        val depth = xml.depth
        val direct = StringBuilder()
        var name: String? = null
        while (true) {
            when (xml.next()) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (xml.depth == depth) direct.append(xml.text.orEmpty())
                XmlPullParser.START_TAG -> content(xml).let { text -> if (xml.name?.endsWith("name") == true && name == null) name = text }
                XmlPullParser.END_TAG -> if (xml.depth == depth) break
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return (name ?: direct.toString()).trim().ifEmpty { null }
    }
}

/** Feeds write dates in many ways, some of them wrong. This accepts everything seen in the catalogue. */
object Dates {
    private val rfc = Regex("""(\d{1,2})\s+([A-Za-z]{3})[a-z]*\.?\s+(\d{2,4})\s+(\d{1,2}):(\d{2})(?::(\d{2}))?\s*(\S*)""")
    private val iso = Regex("""(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::(\d{2}))?(?:\.\d+)?\s*(\S*))?""")
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val zones = mapOf("EST" to -300, "EDT" to -240, "CST" to -360, "CDT" to -300, "MST" to -420, "MDT" to -360, "PST" to -480, "PDT" to -420, "BST" to 60, "IST" to 330, "CET" to 60, "CEST" to 120)

    fun parse(text: String): Long? = runCatching {
        rfc.find(text)?.destructured?.let { (d, mon, y, h, min, s, zone) ->
            val month = months.indexOf(mon.lowercase()) + 1
            if (month == 0) return@runCatching null
            val year = y.toInt().let { if (it < 100) 2000 + it else it }
            return@runCatching millis(LocalDateTime.of(year, month, d.toInt(), h.toInt(), min.toInt(), s.ifEmpty { "0" }.toInt()), zone)
        }
        iso.find(text)?.destructured?.let { (y, mon, d, h, min, s, zone) ->
            val day = LocalDate.of(y.toInt(), mon.toInt(), d.toInt())
            millis(day.atTime(h.ifEmpty { "0" }.toInt(), min.ifEmpty { "0" }.toInt(), s.ifEmpty { "0" }.toInt().coerceAtMost(59)), zone)
        }
    }.getOrNull()

    private fun millis(at: LocalDateTime, zone: String) = at.toInstant(ZoneOffset.UTC).toEpochMilli() - offset(zone) * 60_000L

    private fun offset(zone: String): Int {
        zones[zone]?.let { return it }
        val match = Regex("""^([+-])(\d{2}):?(\d{2})""").find(zone) ?: return 0
        val (sign, h, m) = match.destructured
        return (h.toInt() * 60 + m.toInt()) * if (sign == "-") -1 else 1
    }
}

object Text {
    private val tags = Regex("""<(script|style)[\s\S]*?</\1>|<[^>]*>""", RegexOption.IGNORE_CASE)
    private val spaces = Regex("""[\s\u00A0\u200B\u200C\uFEFF]+""")
    private val entity = Regex("""&(#x?[0-9a-fA-F]+|[a-zA-Z]+\d?);""")
    private val img = Regex("""<img[^>]+?src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val named = mapOf(
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ", "rsquo" to "’", "lsquo" to "‘", "rdquo" to "”", "ldquo" to "“",
        "hellip" to "…", "mdash" to "—", "ndash" to "–", "pound" to "£", "euro" to "€", "eacute" to "é", "egrave" to "è", "uuml" to "ü", "ouml" to "ö", "auml" to "ä",
        "ccedil" to "ç", "ntilde" to "ñ", "deg" to "°", "bull" to "•", "middot" to "·", "copy" to "©", "reg" to "®", "trade" to "™",
    )

    fun entities(text: String): String = if ('&' !in text) text else entity.replace(text) { match ->
        val code = match.groupValues[1]
        when {
            code.startsWith("#x", true) -> code.drop(2).toIntOrNull(16)?.let(::character)
            code.startsWith("#") -> code.drop(1).toIntOrNull()?.let(::character)
            else -> named[code]
        } ?: match.value
    }

    private fun character(code: Int) = if (Character.isValidCodePoint(code)) String(Character.toChars(code)) else null

    /** Entities are resolved twice because many feeds escape their markup twice. */
    fun plain(html: String): String = entities(entities(html).let { if ('<' in it) tags.replace(it, " ") else it }).replace(spaces, " ").trim()

    fun shorten(text: String, limit: Int): String {
        if (text.length <= limit) return text
        val cut = text.lastIndexOf(' ', limit).takeIf { it > limit / 2 } ?: limit
        return text.take(cut).trimEnd(',', '.', ' ', ';', ':') + "…"
    }

    fun firstImage(html: String): String? {
        if (html.isEmpty()) return null
        val source = if ("<img" in html) html else entities(html)
        // Tracking pixels also arrive as images.
        return img.findAll(source).map { entities(it.groupValues[1]) }.firstOrNull { it.startsWith("http") && "pixel" !in it && "1x1" !in it && ".gif" !in it }
    }

    private val tracking = Regex("""^(utm_.*|at_medium|at_campaign|traffic_source|maca|ex_cid|cmp|cmpid|ref|src|partner|emc|fbclid|gclid|ftag|taid)$""", RegexOption.IGNORE_CASE)

    /** Without tracking parameters the same story from two feeds has one address. */
    fun cleanLink(url: String): String {
        val bare = url.substringBefore('#')
        val query = bare.substringAfter('?', "")
        if (query.isEmpty()) return bare
        val kept = query.split('&').filterNot { tracking.matches(it.substringBefore('=')) }
        return bare.substringBefore('?') + if (kept.isEmpty()) "" else kept.joinToString("&", "?")
    }

    /** Some feeds link a thumbnail although the same picture exists in a useful size at a predictable address. */
    fun betterImage(url: String): String {
        val full = entities(url).let { if (it.startsWith("//")) "https:$it" else it.replaceFirst("http://", "https://") }
        return when {
            "ichef.bbci.co.uk" in full -> full.replace(Regex("""/(standard|ws)/\d+/"""), "/$1/800/")
            else -> full
        }
    }
}

object Breaking {
    // Capitals, or the word followed by a colon or "news". "Breaking Bad returns" is not an alert.
    private val marker = Regex("""^\W*(?:(?:BREAKING NEWS|BREAKING|JUST IN|URGENT|NEWS ALERT)\b(?!\s+[a-z])|(?:[Bb]reaking [Nn]ews|[Bb]reaking|[Jj]ust [Ii]n)\s*[:|\-–—]|ব্রেকিং(?:\s*নিউজ)?)\s*[:|\-–—!]*\s*""")

    fun isBreaking(text: String) = marker.containsMatchIn(text)

    /** The label is drawn separately, so the headline doesn't need to repeat it. */
    fun strip(text: String): String = marker.replaceFirst(text, "").ifBlank { text }
}
