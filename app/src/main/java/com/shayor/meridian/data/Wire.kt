package com.shayor.meridian.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * The live wire: posts by verified newsroom accounts, pushed over Bluesky's public Jetstream the moment they are published.
 * It stays connected while anyone [hold]s it, which is the visible app, or the alert service if the reader turned it on.
 */
class Wire(context: Context, client: OkHttpClient, private val scope: CoroutineScope, private val sources: () -> List<Source>, private val deliver: (List<Story>) -> Unit) {
    enum class State { Off, Connecting, Live }

    private val http = client.newBuilder().pingInterval(90, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).build()
    private val holders = HashSet<String>()
    private val status = MutableStateFlow(State.Off)
    val state: StateFlow<State> = status

    private var socket: WebSocket? = null
    private var retry: Job? = null
    private var failures = 0

    /** Position in the stream in microseconds. A short gap is replayed from here. */
    @Volatile
    private var cursor = 0L

    init {
        context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = synchronized(this@Wire) {
                if (holders.isNotEmpty() && status.value != State.Live) connect()
            }
        })
    }

    @Synchronized
    fun hold(who: String) {
        if (holders.add(who) && socket == null) connect()
    }

    @Synchronized
    fun release(who: String) {
        if (holders.remove(who) && holders.isEmpty()) disconnect()
    }

    /** Connects again after the reader switched sources on or off. */
    @Synchronized
    fun restart() {
        if (holders.isEmpty()) return
        disconnect()
        connect()
    }

    private fun disconnect() {
        retry?.cancel()
        socket?.cancel()
        socket = null
        status.value = State.Off
    }

    @Synchronized
    private fun connect() {
        retry?.cancel()
        socket?.cancel()
        val ids = sources().mapNotNull { it.did }
        if (ids.isEmpty()) {
            socket = null
            status.value = State.Off
            return
        }
        status.value = State.Connecting
        val recent = System.currentTimeMillis() - cursor / 1000 < REPLAY
        val url = "$STREAM?wantedCollections=app.bsky.feed.post" + ids.joinToString("") { "&wantedDids=$it" } + if (recent) "&cursor=$cursor" else ""
        socket = http.newWebSocket(Request.Builder().url(url).build(), Listener())
    }

    private inner class Listener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (webSocket !== socket) return
            failures = 0
            status.value = State.Live
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (webSocket !== socket) return
            runCatching {
                val event = JSONObject(text)
                cursor = event.optLong("time_us", cursor)
                val commit = event.optJSONObject("commit") ?: return
                if (commit.optString("operation") != "create") return
                val did = event.getString("did")
                val source = Catalog.all.find { it.did == did } ?: return
                Posts.story(commit.getJSONObject("record"), source, did, commit.getString("rkey"), System.currentTimeMillis())?.let { deliver(listOf(it)) }
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = lost(webSocket)
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = lost(webSocket)
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }
    }

    private fun lost(old: WebSocket) = synchronized(this) {
        if (old !== socket) return@synchronized
        socket = null
        if (holders.isEmpty()) return@synchronized
        status.value = State.Connecting
        val wait = (2_000L shl failures.coerceAtMost(6)).coerceAtMost(120_000L)
        failures++
        retry = scope.launch {
            delay(wait)
            connect()
        }
    }

    /** Recent posts of every newsroom. The stream only replays short gaps well, so longer ones are filled from here. */
    suspend fun catchUp(perSource: Int = 12): List<Story> = coroutineScope {
        val gate = Semaphore(6)
        val now = System.currentTimeMillis()
        // Videos are asked for separately: newsrooms post far more links, which would push them out of the newest few.
        sources().filter { it.did != null }.flatMap { listOf(it to "posts_no_replies", it to "posts_with_video") }.map { (source, kind) ->
            async {
                gate.withPermit {
                    runCatching {
                        val url = "$API/app.bsky.feed.getAuthorFeed?actor=${source.did}&limit=$perSource&filter=$kind"
                        val json = JSONObject(http.fetch(Request.Builder().url(url).cacheControl(Repository.ASK).build()) { it.body.string() })
                        val feed = json.getJSONArray("feed")
                        (0 until feed.length()).mapNotNull { i ->
                            val item = feed.getJSONObject(i)
                            if (item.has("reason")) return@mapNotNull null // a repost of someone else
                            val post = item.getJSONObject("post")
                            Posts.story(post.getJSONObject("record"), source, source.did!!, post.getString("uri").substringAfterLast('/'), now)?.takeIf { now - it.time < 3 * DAY }
                        }
                    }.getOrDefault(emptyList())
                }
            }
        }.awaitAll().flatten()
    }

    private companion object {
        const val STREAM = "wss://jetstream2.us-east.bsky.network/subscribe"
        const val API = "https://public.api.bsky.app/xrpc"
        const val REPLAY = 30 * MINUTE
    }
}

/** Turns a newsroom's post into a story. */
object Posts {
    private val links = Regex("""\s*(?:https?://\S+|\b(?:[a-z0-9-]+\.)+[a-z]{2,}/\S+)""", RegexOption.IGNORE_CASE)
    private val lead = Regex("""\s*(?:Read more|Follow live|Full story|Details|More|Watch|Listen)\s*[:➡️👉→]*\s*$""", RegexOption.IGNORE_CASE)

    fun story(record: JSONObject, source: Source, did: String, key: String, now: Long): Story? {
        val embed = record.optJSONObject("embed")?.let { it.optJSONObject("media") ?: it }
        val film = embed?.optJSONObject("video")?.optJSONObject("ref")?.optString("\$link")?.ifEmpty { null }
        // A video under the newsroom's own post belongs to its story. Any other reply is conversation.
        val above = record.optJSONObject("reply")
        if (above != null && (film == null || above.optJSONObject("root")?.optString("uri")?.startsWith("at://$did/") != true)) return null
        val langs = record.optJSONArray("langs")
        if (langs != null && langs.length() > 0 && (0 until langs.length()).none { langs.getString(it).startsWith(source.lang.code) }) return null
        val raw = record.optString("text")
        val text = Text.plain(links.replace(raw, "")).replace(lead, "").trim()
        val card = embed?.optJSONObject("external")
        val title = card?.optString("title")?.let(Text::plain)?.takeIf { it.length > 12 }
        val headline = if (Breaking.isBreaking(text) || title == null) text else title
        if (headline.length < 16) return null
        val thumb = card?.optJSONObject("thumb") ?: embed?.optJSONArray("images")?.optJSONObject(0)?.optJSONObject("image")
        val picture = thumb?.optJSONObject("ref")?.optString("\$link")?.ifEmpty { null }
        val link = card?.optString("uri")?.ifEmpty { null } ?: facetLink(record) ?: "https://bsky.app/profile/$did/post/$key"
        val stream = film?.let { "https://video.bsky.app/watch/${did.replace(":", "%3A")}/$it" }
        val summary = card?.optString("description")?.let(Text::plain)?.ifEmpty { null } ?: text
        val about = Text.cleanLink(link)
        // A video is a story of its own, even when the post links to an article.
        val url = if (film != null) "https://bsky.app/profile/$did/post/$key" else about
        return Story(
            url = url,
            title = Text.shorten(Breaking.strip(headline), 220),
            summary = Text.shorten(summary, 420).takeIf { it != headline }.orEmpty(),
            image = stream?.let { "$it/thumbnail.jpg" } ?: picture?.let { "https://cdn.bsky.app/img/feed_thumbnail/plain/$did/$it" },
            source = source.id,
            topic = Catalog.topicOf(about, subject(source.group)),
            time = (Dates.parse(record.optString("createdAt")) ?: now).coerceAtMost(now),
            author = null,
            lang = source.lang,
            wire = true,
            breaking = Breaking.isBreaking(raw),
            video = stream?.let { "$it/playlist.m3u8" },
        )
    }

    private fun subject(group: Group) = when (group) {
        Group.Business -> Topic.Business
        Group.Tech -> Topic.Tech
        Group.Science -> Topic.Science
        Group.Culture -> Topic.Culture
        Group.Sport -> Topic.Sport
        else -> Topic.General
    }

    private fun facetLink(record: JSONObject): String? {
        val facets = record.optJSONArray("facets") ?: return null
        for (i in 0 until facets.length()) {
            val features = facets.getJSONObject(i).optJSONArray("features") ?: continue
            for (k in 0 until features.length()) features.getJSONObject(k).optString("uri").takeIf { it.startsWith("http") }?.let { return it }
        }
        return null
    }
}
