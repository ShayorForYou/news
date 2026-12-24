package com.shayor.meridian.data

import android.content.Context
import android.os.Process
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Cache
import okhttp3.CacheControl
import okhttp3.Dispatcher
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class Refused(val code: Int) : IOException("HTTP $code")

/**
 * Threads for work nobody is waiting for with a finger on the screen. The system gives them only what the interface leaves
 * over, so loading dozens of feeds can't make a swipe stutter.
 */
private fun background(threads: Int, name: String): CoroutineDispatcher = Executors.newFixedThreadPool(threads) { work ->
    Thread({
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        work.run()
    }, name).apply { isDaemon = true }
}.asCoroutineDispatcher()

private val Loading = background(10, "feeds")
private val Editing = background(1, "edition")

/** Runs a request off the main thread. Cancelling the coroutine interrupts it. */
suspend fun <T> OkHttpClient.fetch(request: Request, on: CoroutineDispatcher = Dispatchers.IO, read: (Response) -> T): T = runInterruptible(on) {
    newCall(request).execute().use { response ->
        if (!response.isSuccessful) throw Refused(response.code)
        read(response)
    }
}

class Repository(context: Context, private val prefs: PrefStore, private val scope: CoroutineScope) {
    /** Feeds go through the disk cache, which also asks servers whether anything changed instead of loading it again. */
    val http: OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(context.cacheDir, "feeds"), 24L * 1024 * 1024))
        .dispatcher(Dispatcher().apply { maxRequests = 24; maxRequestsPerHost = 6 })
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS)
        .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", AGENT).build()) }
        .build()

    val store = Store(context)
    val wire = Wire(context, http, scope, { prefs.now.sources }) { scope.launch { accept(it) } }

    private val current = MutableStateFlow<Edition?>(null)
    /** Null until the stories on the phone have been read. */
    val edition: StateFlow<Edition?> = current

    private val busy = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = busy

    private val problem = MutableStateFlow(false)
    /** Whether the last refresh reached no source at all. */
    val offline: StateFlow<Boolean> = problem

    /** Told about stories nobody has seen yet. Set once, by the alerts. */
    var onFresh: suspend (List<Story>) -> Unit = {}

    @Volatile
    private var stories: Map<String, Story> = emptyMap()
    private val guard = Any()
    private val dirty = Channel<Unit>(Channel.CONFLATED)
    private val single = Mutex()

    private val counted = AtomicInteger()
    /** New stories the current or latest refresh has brought so far. */
    val arrived: Int get() = counted.get()

    @Volatile
    var refreshedAt = 0L
        private set

    init {
        scope.launch(Dispatchers.IO) {
            val kept = store.since(System.currentTimeMillis() - 3 * DAY)
            synchronized(guard) { stories = kept.associateBy { it.url } + stories }
            dirty.trySend(Unit)
        }
        scope.launch(Editing) {
            for (signal in dirty) {
                current.value = make()
                // Stories arrive in bursts, and one new edition per burst is enough. An empty screen fills faster.
                delay(if (busy.value && (current.value?.clusters?.size ?: 0) > 30) 2500 else 600)
            }
        }
        scope.launch {
            prefs.flow.map { listOf(it.topics, it.langs, it.switched, it.muted, it.custom) }.distinctUntilChanged().drop(1).collect { dirty.trySend(Unit) }
        }
    }

    private fun make(): Edition {
        val now = System.currentTimeMillis()
        val p = prefs.now
        val on = p.sources.mapTo(HashSet()) { it.id }
        val muted = p.muted.map { it.lowercase() }
        val visible = stories.values.filter { story ->
            story.source in on && now - story.time < 3 * DAY && (muted.isEmpty() || (story.title + " " + story.summary).lowercase().let { text -> muted.none { it in text } })
        }.sortedByDescending { it.time }
        val clusters = Clusters.build(visible).sortedByDescending { it.lead.time }
        // While feeds are still coming in, the first ones would fill the briefing, and it would change with every other one.
        val before = current.value?.briefing.orEmpty()
        val briefing = if (busy.value && before.size >= 5) before else Clusters.briefing(clusters, now, p.topics)
        val urgent = clusters.filter { Clusters.isUrgent(it, now) }.sortedByDescending { it.newest }.take(5)
        return Edition(
            stories = visible,
            clusters = clusters,
            briefing = briefing,
            breaking = urgent,
            topics = clusters.groupBy { it.lead.topic },
            wire = visible.filter { it.wire }.take(250),
            videos = visible.filter { it.video != null }.take(40),
            made = now,
        )
    }

    /** Loads every feed at once. Returns the number of new stories, or -1 when a refresh was already running. */
    suspend fun refresh(): Int {
        if (!single.tryLock()) return -1
        counted.set(0)
        busy.value = true
        val fresh = try {
            val sources = prefs.now.sources
            val now = System.currentTimeMillis()
            coroutineScope {
                val gate = Semaphore(12)
                val jobs = sources.flatMap { source -> source.feeds.map { source to it } }.map { (source, feed) ->
                    async(Loading) {
                        val found = gate.withPermit {
                            try {
                                load(source, feed, now)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                null // one outlet being down must not stop the others
                            }
                        }
                        if (found != null) accept(found).also { counted.addAndGet(it) } else -1
                    }
                }
                val posts = async(Loading) { accept(wire.catchUp()).also { counted.addAndGet(it) } }
                val results = jobs.awaitAll()
                posts.await()
                val reached = results.count { it >= 0 }
                problem.value = reached == 0 && sources.any { it.feeds.isNotEmpty() }
                if (reached > 0) refreshedAt = System.currentTimeMillis()
            }
            withContext(Dispatchers.IO) { store.prune(now) }
            arrived
        } finally {
            busy.value = false
            single.unlock()
        }
        // Not left to the next burst: whoever waited for the refresh sees its stories the moment it ends.
        withContext(Editing) { current.value = make() }
        return fresh
    }

    private suspend fun load(source: Source, feed: Feed, now: Long): List<Story> =
        http.fetch(Request.Builder().url(feed.url).cacheControl(ASK).build(), Loading) { response ->
            FeedParser.parse(response.body.byteStream(), source, feed.topic, now).stories.filter { now - it.time < 3 * DAY }
        }

    /** Stores what arrived and passes on what is new. Returns how much that was. */
    private suspend fun accept(found: List<Story>): Int {
        if (found.isEmpty()) return 0
        val fresh = withContext(Loading) { store.merge(found) }
        synchronized(guard) {
            val next = HashMap(stories)
            for (story in found) next[story.url]?.let { known ->
                // The first feed to carry a story may not know its subject; a later one can fill that in.
                val topic = if (known.topic == Topic.General) story.topic else known.topic
                next[story.url] = known.copy(title = story.title, summary = story.summary.ifEmpty { known.summary }, image = story.image ?: known.image, topic = topic, video = story.video ?: known.video)
            }
            for (story in fresh) if (story.url !in next) next[story.url] = story
            stories = next
        }
        dirty.trySend(Unit)
        if (fresh.isNotEmpty()) onFresh(fresh)
        return fresh.size
    }

    /** The grouping of everything on the phone right now, for alerts, which can't wait for the next edition. */
    fun editionNow(): Edition = make().also { current.value = it }

    suspend fun story(id: Long): Story? = stories.values.find { it.id == id } ?: withContext(Dispatchers.IO) { store.byId(id) }

    suspend fun setSaved(story: Story, saved: Boolean) {
        change(story) { it.copy(saved = saved) }
        withContext(Dispatchers.IO) { store.setSaved(story.url, if (saved) System.currentTimeMillis() else 0) }
        if (saved && story.video == null) body(story) // so it can be read without a connection
    }

    suspend fun setRead(story: Story) {
        change(story) { it.copy(read = true) }
        withContext(Dispatchers.IO) { store.setRead(story.url, System.currentTimeMillis()) }
    }

    suspend fun clearHistory() {
        synchronized(guard) { stories = stories.mapValues { if (it.value.read) it.value.copy(read = false) else it.value } }
        withContext(Dispatchers.IO) { store.clearHistory() }
        dirty.trySend(Unit)
    }

    private fun change(story: Story, edit: (Story) -> Story) {
        synchronized(guard) { stories[story.url]?.let { stories = stories + (story.url to edit(it)) } }
        dirty.trySend(Unit)
    }

    /** The readable text of a story, from the phone if it was opened before. */
    suspend fun body(story: Story): Body? = withContext(Dispatchers.IO) {
        store.body(story.url)?.let { kept -> runCatching { Body.read(kept) }.getOrNull()?.let { return@withContext it } }
        try {
            val body = http.fetch(Request.Builder().url(story.url).header("Accept", "text/html").build()) { response ->
                val type = response.body.contentType()
                if (type != null && type.subtype != "html" && "xml" !in type.subtype) throw IOException("Not a page")
                Reader.extract(response.body.string(), response.request.url.toString())
            }
            if (body.blocks.isNotEmpty() || body.locked) store.keepBody(story.url, body.write())
            body
        } catch (e: CancellationException) {
            throw e
        } catch (e: Refused) {
            // The publisher answered and said no. That is its choice, not a fault in the connection.
            if (e.code in 400..499) Body(emptyList()) else null
        } catch (e: Exception) {
            null
        }
    }

    /** Reads the feed at an address, or finds the one that belongs to a web page. */
    suspend fun discover(address: String): Source? = withContext(Dispatchers.IO) {
        val url = address.trim().let { if ("://" in it) it else "https://$it" }.toHttpUrlOrNull() ?: return@withContext null
        suspend fun attempt(at: String): Source? = runCatching {
            http.fetch(Request.Builder().url(at).build()) { response ->
                val host = response.request.url.host.removePrefix("www.").removePrefix("feeds.")
                val probe = PrefStore.custom("mine", "", "", 0, at)
                val feed = FeedParser.parse(response.body.byteStream(), probe, Topic.General, System.currentTimeMillis())
                if (feed.stories.isEmpty()) null else {
                    val name = Text.shorten(feed.title.ifEmpty { host }, 40)
                    val colors = listOf(0xFF2F62B5, 0xFF1C8A4B, 0xFF6A35E8, 0xFFC4452D, 0xFF0F7B6C, 0xFFB3202A)
                    PrefStore.custom("mine-${Story.hash(at)}", name, name.take(2), colors[(Story.hash(at) and 0xFFFF).toInt() % colors.size], at)
                }
            }
        }.getOrNull()
        attempt(url.toString()) ?: runCatching {
            http.fetch(Request.Builder().url(url).build()) { response ->
                Jsoup.parse(response.body.string(), response.request.url.toString()).select("link[rel=alternate][type*=rss],link[rel=alternate][type*=atom]").map { it.attr("abs:href") }.filter { it.startsWith("http") }
            }
        }.getOrDefault(emptyList()).take(3).firstNotNullOfOrNull { attempt(it) }
            // Some sites have a feed without announcing it. These are the usual addresses.
            ?: listOf("/feed/", "/rss/", "/feed.xml", "/rss.xml", "/atom.xml", "/index.xml").firstNotNullOfOrNull { path -> url.resolve(path)?.let { attempt(it.toString()) } }
    }

    companion object {
        /** Always asks the server whether anything changed. Left to itself, the cache answers for minutes or hours without asking. */
        val ASK: CacheControl = CacheControl.Builder().noCache().build()
        private const val AGENT = "Meridian/1.0 (Android; RSS reader)"
    }
}
