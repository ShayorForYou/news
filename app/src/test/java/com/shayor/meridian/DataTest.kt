package com.shayor.meridian

import com.shayor.meridian.data.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DataTest {
    private val now = Instant.parse("2026-12-23T12:00:00Z").toEpochMilli()
    private val source = Catalog.all.first { it.id == "bbc" }
    private fun at(text: String) = Instant.parse(text).toEpochMilli()

    private fun parse(xml: String, topic: Topic = Topic.General) = FeedParser.parse(xml.byteInputStream(), source, topic, now).stories

    private fun story(title: String, from: String, ago: Long = 0, summary: String = "", breaking: Boolean = false, lang: Lang = Lang.English) =
        Story("https://$from.com/${title.hashCode()}", title, summary, null, from, Topic.World, now - ago, null, lang, breaking = breaking)

    @Test fun `reads every date format the catalogue uses`() {
        assertEquals(at("2026-12-23T05:21:15Z"), Dates.parse("Wed, 23 Dec 2026 05:21:15 GMT"))
        assertEquals(at("2026-12-23T10:20:00Z"), Dates.parse("Wed, 23 Dec 2026 16:20 +0600"))
        assertEquals(at("2026-12-23T10:29:34Z"), Dates.parse("Wed, 23 Dec 2026 16:29:34 +06:00"))
        assertEquals(at("2026-12-22T15:37:24Z"), Dates.parse("Tue, 22 Dec 2026 10:37:24 EST"))
        assertEquals(at("2026-06-01T10:43:08Z"), Dates.parse("Mon, 01 Jun 26 16:43:08 +0600"))
        assertEquals(at("2026-12-22T22:54:35Z"), Dates.parse("2026-12-22T17:54:35-05:00"))
        assertEquals(at("2026-12-23T10:30:27Z"), Dates.parse("2026-12-23T10:30:27.411Z"))
        assertEquals(at("2026-12-23T00:00:00Z"), Dates.parse("2026-12-23"))
        assertNull(Dates.parse("yesterday"))
    }

    @Test fun `reads an rss item with cdata, entities and the widest picture`() {
        val found = parse(
            """<?xml version="1.0"?><rss xmlns:media="m"><channel><title>Feed</title><item><title><![CDATA[Rain &amp; wind hit the coast]]></title>
            <description>&lt;p&gt;Ferries were &lt;b&gt;cancelled&lt;/b&gt;.&lt;/p&gt;</description>
            <link>https://example.com/world/storm?at_medium=RSS&amp;id=4</link><pubDate>Wed, 23 Dec 2026 05:21:15 GMT</pubDate>
            <media:content url="https://i.com/a.jpg" width="140" medium="image"/><media:content url="https://i.com/b.jpg" width="700" medium="image"/>
            </item></channel></rss>""",
        ).single()
        assertEquals("Rain & wind hit the coast", found.title)
        assertEquals("Ferries were cancelled .", found.summary)
        assertEquals("https://example.com/world/storm?id=4", found.url)
        assertEquals("https://i.com/b.jpg", found.image)
        assertEquals(Topic.World, found.topic)
    }

    @Test fun `reads atom and rdf`() {
        val atom = parse(
            """<feed><title>T</title><entry><author><name>Ann Lee</name><uri>x</uri></author><title type="html">A settled lawsuit</title>
            <link rel="alternate" href="https://v.com/tech/1"/><published>2026-12-22T17:54:35-05:00</published><updated>2026-12-23T00:00:00Z</updated></entry></feed>""",
        ).single()
        assertEquals("Ann Lee", atom.author)
        assertEquals(Topic.Tech, atom.topic)
        assertEquals(at("2026-12-22T22:54:35Z"), atom.time)
        val rdf = parse("""<rdf xmlns:dc="d"><item><title>Roads blocked in Beirut</title><link>https://d.com/a</link><dc:date>2026-12-23T10:02:00Z</dc:date></item></rdf>""").single()
        assertEquals(at("2026-12-23T10:02:00Z"), rdf.time)
    }

    @Test fun `keeps what came before a broken end and never dates a story in the future`() {
        val found = parse("<rss><item><title>One good story</title><link>https://a.com/1</link><pubDate>Wed, 23 Dec 2027 05:21:15 GMT</pubDate></item><item><title>Bad</wrong>")
        assertEquals(1, found.size)
        assertEquals(now, found[0].time)
    }

    @Test fun `tells alerts from ordinary headlines`() {
        listOf("BREAKING: Parliament dissolved", "Breaking: Quake off Japan", "BREAKING Parliament dissolved", "🚨 JUST IN: Verdict reached", "ব্রেকিং: ঢাকায় ভূমিকম্প").forEach { assertTrue(it, Breaking.isBreaking(it)) }
        listOf("Breaking Bad returns for one night", "Record-breaking heat", "Breaking the silence on grief", "Urgent care clinics close").forEach { assertFalse(it, Breaking.isBreaking(it)) }
        assertEquals("Parliament dissolved", Breaking.strip("BREAKING: Parliament dissolved"))
    }

    @Test fun `groups one event and leaves others apart`() {
        val filler = (1..40).map { story("Unrelated subject$it matter$it topic$it", "s$it") }
        val clusters = Clusters.build(
            filler + listOf(
                story("Clint Eastwood, Hollywood legend, dies aged 96", "bbc", HOUR),
                story("Clint Eastwood dies at 96: remembering the Hollywood legend", "hindu", 2 * HOUR),
                story("Hollywood star Clint Eastwood dead at 96", "npr", 3 * HOUR),
                story("Hollywood studios agree new pay deal with writers", "variety", HOUR),
            ),
        )
        val eastwood = clusters.single { c -> c.stories.any { "Eastwood" in it.title } }
        assertEquals(setOf("bbc", "hindu", "npr"), eastwood.sources.toSet())
        assertEquals(42, clusters.size)
    }

    @Test fun `a video page does not lead when there is an article`() {
        val video = story("Clint Eastwood dies at 96", "a").copy(url = "https://a.com/videos/1", image = "https://a.com/i.jpg")
        val article = story("Clint Eastwood dies at 96 in California", "b", HOUR)
        val clusters = Clusters.build(listOf(video, article) + (1..30).map { story("Other$it thing$it", "s$it") })
        assertEquals(article, clusters.single { it.stories.size == 2 }.lead)
    }

    @Test fun `urgent needs a label or wide coverage, and recent`() {
        assertTrue(Clusters.isUrgent(Cluster(story("a", "x", breaking = true), listOf(story("a", "x", HOUR, breaking = true))), now))
        assertFalse(Clusters.isUrgent(Cluster(story("a", "x"), listOf(story("a", "x", 9 * HOUR, breaking = true))), now))
        assertTrue(Clusters.isUrgent(Cluster(story("a", "x"), listOf("p", "q", "r", "s").map { story("a", it, HOUR) }), now))
        assertFalse(Clusters.isUrgent(Cluster(story("a", "x"), listOf("p", "q", "r").map { story("a", it, HOUR) }), now))
    }

    @Test fun `does not repeat an alert in other words`() {
        assertTrue(Clusters.alike("Magnitude 7.1 earthquake strikes off Japan", "Strong earthquake strikes northern Japan, tsunami warning"))
        assertFalse(Clusters.alike("Magnitude 7.1 earthquake strikes off Japan", "Japan raises interest rates"))
    }

    @Test fun `turns a newsroom post into a story`() {
        val record = JSONObject(
            """{"createdAt":"2026-12-23T10:10:08Z","langs":["en"],"text":"Italy antitrust fines drugmakers reut.rs/3XJ","embed":{"external":{"uri":"https://reut.rs/3XJ",
            "title":"Italy antitrust fines drugmakers over competition","description":"The authority said on Wednesday.","thumb":{"ref":{"${'$'}link":"abc"}}}}}""",
        )
        val reuters = Catalog.all.first { it.id == "reuters" }
        val found = Posts.story(record, reuters, "did:plc:x", "k", now)!!
        assertEquals("Italy antitrust fines drugmakers over competition", found.title)
        assertEquals("https://reut.rs/3XJ", found.url)
        assertEquals("https://cdn.bsky.app/img/feed_thumbnail/plain/did:plc:x/abc", found.image)
        assertNull(Posts.story(record.put("langs", org.json.JSONArray(listOf("fr"))), reuters, "d", "k", now))
        assertNull(Posts.story(record.put("langs", org.json.JSONArray(listOf("en"))).put("reply", JSONObject()), reuters, "d", "k", now))
    }

    @Test fun `turns a newsroom video into a story of its own`() {
        fun record(more: String = "") = JSONObject(
            """{"createdAt":"2026-12-23T10:10:08Z","langs":["en"],"text":"Families collected the coffins of workers killed in a mine blast. reut.rs/4uc"$more,
            "facets":[{"features":[{"uri":"https://reut.rs/4uc"}]}],"embed":{"${'$'}type":"app.bsky.embed.video","video":{"ref":{"${'$'}link":"bafy"},"mimeType":"video/mp4"}}}""",
        )
        val reuters = Catalog.all.first { it.id == "reuters" }
        val found = Posts.story(record(), reuters, "did:plc:x", "k", now)!!
        assertEquals("https://video.bsky.app/watch/did%3Aplc%3Ax/bafy/playlist.m3u8", found.video)
        assertEquals("https://video.bsky.app/watch/did%3Aplc%3Ax/bafy/thumbnail.jpg", found.image)
        assertEquals("https://bsky.app/profile/did:plc:x/post/k", found.url)
        // Under the newsroom's own post it counts, under someone else's it doesn't.
        fun under(who: String) = ""","reply":{"root":{"uri":"at://$who/app.bsky.feed.post/1"}}"""
        assertEquals("k", Posts.story(record(under("did:plc:x")), reuters, "did:plc:x", "k", now)!!.url.substringAfterLast('/'))
        assertNull(Posts.story(record(under("did:plc:other")), reuters, "did:plc:x", "k", now))
    }

    @Test fun `finds the article and respects a paywall`() {
        val long = "The committee met for several hours on Tuesday, and members said that a final decision, long delayed, would follow within days. "
        val page = "<html><body><nav><p>${long}</p></nav><article><h2>Background</h2><p>$long$long</p><p>$long</p><p>Advertisement</p><p>$long$long</p></article><footer><p>$long</p></footer></body></html>"
        val body = Reader.extract(page, "https://a.com/x")
        assertEquals(listOf(Block.Kind.Heading, Block.Kind.Text, Block.Kind.Text, Block.Kind.Text), body.blocks.map { it.kind })
        assertEquals(body, Body.read(body.write()))
        val locked = Reader.extract(page.replace("<body>", "<body><script type=\"application/ld+json\">{\"isAccessibleForFree\": false}</script>"), "https://a.com/x")
        assertTrue(locked.locked && locked.blocks.isEmpty())
    }

    @Test fun `settings survive being written and read`() {
        val prefs = Prefs(
            welcomed = true, theme = ThemeMode.Dark, langs = setOf(Lang.Bangla), topics = setOf(Topic.Sport), switched = mapOf("bbc" to false), keywords = listOf("ঢাকা"),
            custom = listOf(PrefStore.custom("mine-1", "Blog", "Bl", 0xFF2F62B5, "https://b.com/feed")), briefing = -1, textScale = 1.25f,
        )
        assertEquals(prefs, PrefStore.read(PrefStore.write(prefs)))
        assertEquals(Prefs(), PrefStore.read("{}"))
    }

    @Test fun `a summary that is only the opening of the text is noticed`() {
        val body = Body(listOf(Block(Block.Kind.Text, "Bangladesh is exporting table eggs for the first time, with 310,000 eggs set to be shipped to Bhutan.", null)))
        assertTrue(body.opensWith("Bangladesh is exporting table eggs for the first time, with 310,000 eggs set to…"))
        assertFalse(body.opensWith("A first shipment leaves for Bhutan, the ministry says."))
        assertFalse(Body(emptyList()).opensWith("Bangladesh is exporting table eggs for the first time"))
    }

    @Test fun `quiet hours cross midnight`() {
        val prefs = Prefs(quiet = true)
        assertTrue(prefs.isQuiet(23) && prefs.isQuiet(3))
        assertFalse(prefs.isQuiet(7) || prefs.isQuiet(12) || Prefs(quiet = false).isQuiet(3))
    }

    @Test fun `catalogue is consistent`() {
        assertEquals(Catalog.all.size, Catalog.all.map { it.id }.toSet().size)
        Catalog.all.forEach { assertTrue(it.id, it.feeds.isNotEmpty() || it.did != null) }
        assertEquals(Catalog.all.mapNotNull { it.did }.size, Catalog.all.mapNotNull { it.did }.toSet().size)
    }
}
