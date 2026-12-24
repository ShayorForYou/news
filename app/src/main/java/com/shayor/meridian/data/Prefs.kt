package com.shayor.meridian.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class ThemeMode(val label: String) {
    Light("Light"), Dark("Dark"), Auto("Auto");

    fun isDark(system: Boolean) = this == Dark || this == Auto && system
}

@Immutable
data class Prefs(
    val welcomed: Boolean = false,
    val theme: ThemeMode = ThemeMode.Auto,
    val langs: Set<Lang> = setOf(Lang.English),
    val topics: Set<Topic> = Topic.pages.toSet(),
    /** Only what differs from the catalogue, so later versions can change the defaults for everyone else. */
    val switched: Map<String, Boolean> = emptyMap(),
    val custom: List<Source> = emptyList(),
    val keywords: List<String> = emptyList(),
    val muted: List<String> = emptyList(),
    val searches: List<String> = emptyList(),
    val breaking: Boolean = true,
    val instant: Boolean = false,
    /** Hour of the morning briefing, or -1 for none. */
    val briefing: Int = 8,
    val quiet: Boolean = true,
    val refresh: Int = 30,
    val textScale: Float = 1f,
    val serif: Boolean = true,
    val reader: Boolean = true,
    val saver: Boolean = false,
) {
    fun isOn(source: Source) = switched[source.id] ?: source.on

    /** Sources the reader gets stories from: switched on, and in a language they read. */
    val sources: List<Source> get() = (custom + Catalog.all).filter { isOn(it) && (it.lang in langs || it.group == Group.Mine) }

    fun isQuiet(hour: Int) = quiet && (hour >= QUIET_FROM || hour < QUIET_TO)

    companion object {
        const val QUIET_FROM = 22
        const val QUIET_TO = 7
    }
}

class PrefStore(context: Context) {
    private val file: SharedPreferences = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val flow: StateFlow<Prefs> = state
    val now: Prefs get() = state.value

    init {
        Catalog.custom = now.custom.associateBy { it.id }
    }

    @Synchronized
    fun update(change: (Prefs) -> Prefs) {
        val next = change(state.value)
        if (next == state.value) return
        Catalog.custom = next.custom.associateBy { it.id }
        state.value = next
        file.edit().putString("all", write(next)).apply()
    }

    private fun load(): Prefs = file.getString("all", null)?.let { runCatching { read(it) }.getOrNull() } ?: Prefs()

    companion object {
        fun write(p: Prefs): String = JSONObject()
            .put("welcomed", p.welcomed).put("theme", p.theme.name).put("langs", JSONArray(p.langs.map { it.code })).put("topics", JSONArray(p.topics.map { it.name }))
            .put("switched", JSONObject(p.switched)).put("keywords", JSONArray(p.keywords)).put("muted", JSONArray(p.muted)).put("searches", JSONArray(p.searches))
            .put("custom", JSONArray(p.custom.map { JSONObject().put("id", it.id).put("name", it.name).put("mark", it.mark).put("color", it.color).put("feed", it.feeds.first().url) }))
            .put("breaking", p.breaking).put("instant", p.instant).put("briefing", p.briefing).put("quiet", p.quiet).put("refresh", p.refresh)
            .put("textScale", p.textScale.toDouble()).put("serif", p.serif).put("reader", p.reader).put("saver", p.saver)
            .toString()

        fun read(text: String): Prefs {
            val json = JSONObject(text)
            val base = Prefs()
            fun list(key: String) = json.optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) } }
            return Prefs(
                welcomed = json.optBoolean("welcomed"),
                theme = ThemeMode.entries.find { it.name == json.optString("theme") } ?: base.theme,
                langs = list("langs")?.map(Lang::of)?.toSet()?.ifEmpty { null } ?: base.langs,
                topics = list("topics")?.map(Topic::of)?.toSet()?.minus(Topic.General) ?: base.topics,
                switched = json.optJSONObject("switched")?.let { o -> o.keys().asSequence().associateWith { o.getBoolean(it) } } ?: base.switched,
                custom = json.optJSONArray("custom")?.let { a ->
                    List(a.length()) { a.getJSONObject(it) }.map { custom(it.getString("id"), it.getString("name"), it.getString("mark"), it.getLong("color"), it.getString("feed")) }
                } ?: base.custom,
                keywords = list("keywords") ?: base.keywords, muted = list("muted") ?: base.muted, searches = list("searches") ?: base.searches,
                breaking = json.optBoolean("breaking", base.breaking), instant = json.optBoolean("instant", base.instant), briefing = json.optInt("briefing", base.briefing),
                quiet = json.optBoolean("quiet", base.quiet), refresh = json.optInt("refresh", base.refresh), textScale = json.optDouble("textScale", 1.0).toFloat(),
                serif = json.optBoolean("serif", base.serif), reader = json.optBoolean("reader", base.reader), saver = json.optBoolean("saver", base.saver),
            )
        }

        fun custom(id: String, name: String, mark: String, color: Long, feed: String) =
            Source(id, name, mark, color, Group.Mine, Lang.English, listOf(Feed(feed)))
    }
}
