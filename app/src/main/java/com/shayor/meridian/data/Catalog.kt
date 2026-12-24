package com.shayor.meridian.data

import androidx.compose.runtime.Immutable

@Immutable
data class Feed(val url: String, val topic: Topic = Topic.General)

/**
 * An outlet. [feeds] are the RSS or Atom feeds it publishes itself. [did] is the permanent id of its newsroom account on
 * Bluesky, whose verification was checked when the account was added here; its posts arrive the moment they are sent.
 */
@Immutable
data class Source(
    val id: String,
    val name: String,
    val mark: String,
    val color: Long,
    val group: Group,
    val lang: Lang,
    val feeds: List<Feed>,
    val did: String? = null,
    val on: Boolean = true,
)

enum class Group(val label: String) {
    Mine("Added by you"), World("World"), Bangladesh("Bangladesh"), SouthAsia("South Asia"), Business("Business"),
    Tech("Technology"), Science("Science and health"), Culture("Culture"), Sport("Sport"),
}

object Catalog {
    private const val NYT = "https://rss.nytimes.com/services/xml/rss/nyt/"
    private const val BBC = "https://feeds.bbci.co.uk/"
    private const val GUARDIAN = "https://www.theguardian.com/"

    private fun source(
        id: String, name: String, mark: String, color: Long, group: Group, vararg feeds: Feed,
        did: String? = null, lang: Lang = Lang.English, on: Boolean = true,
    ) = Source(id, name, mark, color, group, lang, feeds.toList(), did?.let { "did:plc:$it" }, on)

    val all: List<Source> = listOf(
        source("reuters", "Reuters", "R", 0xFFE8641B, Group.World, did = "jbvnehrrdqoulco4rf5gxg5r"),
        source("ap", "Associated Press", "AP", 0xFFD92B2B, Group.World, did = "a67zdrt4nl2tv2qojpngogbq"),
        source(
            "bbc", "BBC News", "BBC", 0xFFB01C1C, Group.World,
            Feed(BBC + "news/rss.xml"), Feed(BBC + "news/world/rss.xml", Topic.World), Feed(BBC + "news/business/rss.xml", Topic.Business),
            Feed(BBC + "news/technology/rss.xml", Topic.Tech), Feed(BBC + "news/science_and_environment/rss.xml", Topic.Science),
            Feed(BBC + "news/health/rss.xml", Topic.Health), Feed(BBC + "news/entertainment_and_arts/rss.xml", Topic.Culture),
            Feed(BBC + "sport/rss.xml", Topic.Sport),
        ),
        source("aljazeera", "Al Jazeera", "AJ", 0xFFC98A1B, Group.World, Feed("https://www.aljazeera.com/xml/rss/all.xml", Topic.World), did = "2lofqead276vtc5647ye7sl2"),
        source(
            "guardian", "The Guardian", "G", 0xFF1B4F91, Group.World,
            Feed(GUARDIAN + "world/rss", Topic.World), Feed(GUARDIAN + "business/rss", Topic.Business), Feed(GUARDIAN + "technology/rss", Topic.Tech),
            Feed(GUARDIAN + "science/rss", Topic.Science), Feed(GUARDIAN + "culture/rss", Topic.Culture), Feed(GUARDIAN + "sport/rss", Topic.Sport),
            did = "vovinwhtulbsx4mwfw26r5ni",
        ),
        source(
            "nyt", "The New York Times", "NYT", 0xFF2B2B30, Group.World,
            Feed(NYT + "HomePage.xml"), Feed(NYT + "World.xml", Topic.World), Feed(NYT + "Business.xml", Topic.Business),
            Feed(NYT + "Technology.xml", Topic.Tech), Feed(NYT + "Science.xml", Topic.Science),
            did = "eclio37ymobqex2ncko63h4r",
        ),
        source(
            "npr", "NPR", "npr", 0xFF2F62B5, Group.World,
            Feed("https://feeds.npr.org/1001/rss.xml"), Feed("https://feeds.npr.org/1004/rss.xml", Topic.World), Feed("https://feeds.npr.org/1019/rss.xml", Topic.Tech),
            Feed("https://feeds.npr.org/1007/rss.xml", Topic.Science), Feed("https://feeds.npr.org/1128/rss.xml", Topic.Health), Feed("https://feeds.npr.org/1008/rss.xml", Topic.Culture),
            did = "ln72v57ivz2g46uqf4xxqiuh",
        ),
        source("cnn", "CNN", "CNN", 0xFFCB1414, Group.World, did = "dzezcmpb3fhcpns4n4xm4ur5"),
        source("dw", "DW", "DW", 0xFF0A78C8, Group.World, Feed("https://rss.dw.com/rdf/rss-en-world", Topic.World)),
        source(
            "france24", "France 24", "F24", 0xFF2196C9, Group.World,
            Feed("https://www.france24.com/en/rss", Topic.World), Feed("https://www.france24.com/en/sport/rss", Topic.Sport), Feed("https://www.france24.com/en/business-tech/rss", Topic.Business),
            on = false,
        ),
        source("sky", "Sky News", "Sky", 0xFFA3171E, Group.World, Feed("https://feeds.skynews.com/feeds/rss/home.xml"), Feed("https://feeds.skynews.com/feeds/rss/world.xml", Topic.World), did = "tshrll7hb5scyeg4m6nitxtr"),
        source("un", "UN News", "UN", 0xFF3E8EDE, Group.World, Feed("https://news.un.org/feed/subscribe/en/news/all/rss.xml", Topic.World), on = false),
        source("abc", "ABC News", "abc", 0xFF24477F, Group.World, Feed("https://abcnews.go.com/abcnews/topstories"), on = false),
        source("cbs", "CBS News", "CBS", 0xFF1D3C6E, Group.World, Feed("https://www.cbsnews.com/latest/rss/main"), Feed("https://www.cbsnews.com/latest/rss/health", Topic.Health), did = "3bxtpdpr73tf7tldv5q4oyqc", on = false),
        source("nbc", "NBC News", "NBC", 0xFF5B4BB5, Group.World, did = "wmho6q2uiyktkam3jsvrms3s", on = false),
        source("wapo", "The Washington Post", "WP", 0xFF333338, Group.World, did = "k5nskatzhyxersjilvtnz4lh", on = false),
        source("politico", "Politico", "P", 0xFFC22F2F, Group.World, did = "yf6hctt2ug3qyfty4in64yob", on = false),
        source("axios", "Axios", "Ax", 0xFF2E6BE6, Group.World, did = "f6avy7jkujdhusski5n64joj", on = false),
        source("thehill", "The Hill", "TH", 0xFF2A5D8F, Group.World, did = "longoqrn76dzlzuczatyu6np", on = false),
        source("euronews", "Euronews", "eu", 0xFF1F6FD0, Group.World, did = "6uybbvnd3pfjh5oztjngzdss", on = false),
        source("propublica", "ProPublica", "PP", 0xFF3D4A57, Group.World, did = "k4jt6heuiamymgi46yeuxtpt", on = false),

        source("tbs", "The Business Standard", "TBS", 0xFFB3202A, Group.Bangladesh, Feed("https://www.tbsnews.net/bangladesh/rss.xml", Topic.Bangladesh), Feed("https://www.tbsnews.net/top-news/rss.xml", Topic.Bangladesh)),
        source("prothomalo-en", "Prothom Alo English", "PA", 0xFFD9342B, Group.Bangladesh, Feed("https://en.prothomalo.com/feed/", Topic.Bangladesh)),
        source("prothomalo", "প্রথম আলো", "প্র", 0xFFD9342B, Group.Bangladesh, Feed("https://www.prothomalo.com/feed/", Topic.Bangladesh), lang = Lang.Bangla),
        source("bbc-bn", "বিবিসি বাংলা", "BBC", 0xFFB01C1C, Group.Bangladesh, Feed(BBC + "bengali/rss.xml", Topic.Bangladesh), lang = Lang.Bangla),
        source("jagonews", "জাগো নিউজ", "জা", 0xFF1C8A4B, Group.Bangladesh, Feed("https://www.jagonews24.com/rss/rss.xml", Topic.Bangladesh), lang = Lang.Bangla),
        source("banglatribune", "বাংলা ট্রিবিউন", "বাং", 0xFF1F5FA8, Group.Bangladesh, Feed("https://www.banglatribune.com/feed/", Topic.Bangladesh), lang = Lang.Bangla),
        source("dhakapost", "ঢাকা পোস্ট", "ঢা", 0xFF0F7B6C, Group.Bangladesh, Feed("https://www.dhakapost.com/rss/rss.xml", Topic.Bangladesh), lang = Lang.Bangla),
        source("risingbd", "রাইজিংবিডি", "রা", 0xFFC4452D, Group.Bangladesh, Feed("https://www.risingbd.com/rss/rss.xml", Topic.Bangladesh), lang = Lang.Bangla, on = false),
        source("dw-bn", "ডয়চে ভেলে", "DW", 0xFF0A78C8, Group.Bangladesh, Feed("https://rss.dw.com/xml/rss-ben-all", Topic.World), lang = Lang.Bangla, on = false),

        source("hindu", "The Hindu", "H", 0xFF245C8A, Group.SouthAsia, Feed("https://www.thehindu.com/news/international/feeder/default.rss", Topic.World)),
        source("ndtv", "NDTV", "ND", 0xFFC8262C, Group.SouthAsia, Feed("https://feeds.feedburner.com/ndtvnews-top-stories"), on = false),
        source("toi", "Times of India", "TOI", 0xFFB5202B, Group.SouthAsia, Feed("https://timesofindia.indiatimes.com/rssfeedstopstories.cms"), on = false),

        source("bloomberg", "Bloomberg", "B", 0xFF5A35D6, Group.Business, did = "uewxgchsjy4kmtu7dcxa77us"),
        source("cnbc", "CNBC", "CN", 0xFF1779BA, Group.Business, Feed("https://www.cnbc.com/id/10001147/device/rss/rss.html", Topic.Business), did = "m7ks2xhfuku7errrtfjux2lg"),
        source("ft", "Financial Times", "FT", 0xFFB3705A, Group.Business, did = "5u54z2qgkq43dh2nzwzdbbhb", on = false),
        source("wsj", "The Wall Street Journal", "WSJ", 0xFF34343A, Group.Business, did = "i3fhjvvkbmirhyu4aeihhrnv", on = false),
        source("economist", "The Economist", "E", 0xFFD8232A, Group.Business, did = "mhzk3blh4pfxo3fqh2meowbb", on = false),

        source("verge", "The Verge", "V", 0xFF6A35E8, Group.Tech, Feed("https://www.theverge.com/rss/index.xml", Topic.Tech), did = "7exlcsle4mjfhu3wnhcgizz6"),
        source("ars", "Ars Technica", "ars", 0xFFE0592A, Group.Tech, Feed("https://feeds.arstechnica.com/arstechnica/index", Topic.Tech), did = "wld6fad6xsm4tz4kfkoikun2"),
        source("techcrunch", "TechCrunch", "TC", 0xFF17934B, Group.Tech, Feed("https://techcrunch.com/feed/", Topic.Tech), did = "vtpyqvwce4x6gpa5dcizqecy"),
        source("wired", "WIRED", "W", 0xFF2A2A2E, Group.Tech, Feed("https://www.wired.com/feed/rss", Topic.Tech), on = false),
        source("engadget", "Engadget", "en", 0xFF5C46C7, Group.Tech, Feed("https://www.engadget.com/rss.xml", Topic.Tech), on = false),

        source("nature", "Nature", "n", 0xFF9C2A3C, Group.Science, did = "vrsppvjc5fysqnm2zshiirey"),
        source("sciencedaily", "ScienceDaily", "SD", 0xFF1E8C7E, Group.Science, Feed("https://www.sciencedaily.com/rss/all.xml", Topic.Science), on = false),
        source("stat", "STAT", "ST", 0xFF14806F, Group.Science, Feed("https://www.statnews.com/feed/", Topic.Health), did = "dawci6skpmelnlja3lygz3p7"),

        source("variety", "Variety", "Va", 0xFF2D7FA6, Group.Culture, Feed("https://variety.com/feed/", Topic.Culture)),
        source("rollingstone", "Rolling Stone", "RS", 0xFFCF2036, Group.Culture, Feed("https://www.rollingstone.com/feed/", Topic.Culture), on = false),

        source("espn", "ESPN", "ES", 0xFFD0232B, Group.Sport, Feed("https://www.espn.com/espn/rss/news", Topic.Sport), did = "x7d6j54pm22ufehkes6jo4jf"),
        source("skysports", "Sky Sports", "SS", 0xFF1E4FA0, Group.Sport, Feed("https://www.skysports.com/rss/12040", Topic.Sport)),
        source("cricinfo", "ESPNcricinfo", "ci", 0xFF1389C9, Group.Sport, Feed("https://www.espncricinfo.com/rss/content/story/feeds/0.xml", Topic.Sport)),
    )

    private val byId = all.associateBy { it.id }

    /** Sources the reader added. Kept here so that views can look up any source by id. */
    @Volatile
    var custom: Map<String, Source> = emptyMap()

    fun find(id: String): Source? = byId[id] ?: custom[id]

    private val paths: Map<String, Topic> = buildMap {
        fun put(topic: Topic, vararg words: String) = words.forEach { put(it, topic) }
        put(Topic.Sport, "sport", "sports", "football", "cricket", "soccer", "tennis", "nfl", "nba", "nhl", "mlb", "golf", "f1")
        put(Topic.Business, "business", "economy", "markets", "money", "finance", "companies", "economic", "stock", "business-tech", "investing")
        put(Topic.Tech, "technology", "tech", "ai-artificial-intelligence", "science-technology", "ai", "gadgets", "information-technology")
        put(Topic.Science, "science", "climate", "environment", "space", "climate-environment", "science_and_environment")
        put(Topic.Health, "health", "well", "wellness", "coronavirus")
        put(
            Topic.Culture, "culture", "entertainment", "arts", "music", "film", "movies", "books", "tv-and-radio", "entertainment_and_arts", "style",
            "artanddesign", "stage", "television", "theater", "glitz", "tv",
        )
        put(Topic.World, "world", "international", "world-news", "middleeast", "asia", "europe", "africa", "us-news", "americas", "asia-pacific")
        put(Topic.Bangladesh, "bangladesh", "national", "country", "politics-bd")
    }

    /** Reads the subject from the sections in a link, which outlets fill in more reliably than feed categories. */
    fun topicOf(url: String, fallback: Topic): Topic {
        // A feed that is already about one subject knows better than the link does.
        if (fallback != Topic.General && fallback != Topic.Bangladesh && fallback != Topic.World) return fallback
        val path = url.substringAfter("://").substringAfter('/', "").substringBefore('?').lowercase()
        for (part in path.split('/').dropLast(1)) paths[part]?.let { found ->
            // "World" on a page about Bangladesh is meant; the other way round is too.
            return found
        }
        return fallback
    }
}
