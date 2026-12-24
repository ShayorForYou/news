package com.shayor.meridian.alerts

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.shayor.meridian.MainActivity
import com.shayor.meridian.R
import com.shayor.meridian.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar

/**
 * Decides which stories deserve an interruption. The same event is announced once, however many outlets report it, and
 * while the app is open it shows a banner instead of a notification.
 */
class Alerts(private val context: Context, private val prefs: PrefStore, private val repository: Repository, private val scope: CoroutineScope) {
    private val manager = NotificationManagerCompat.from(context)
    private val lock = Mutex()
    private val pending = LinkedHashMap<Long, Story>()
    private var soon: Job? = null

    /** Whether the app is on screen. */
    @Volatile
    var visible = false

    private val banners = MutableSharedFlow<Story>(extraBufferCapacity = 4)
    val banner: SharedFlow<Story> = banners

    init {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(BREAKING, "Breaking news", NotificationManager.IMPORTANCE_HIGH).apply { description = "Major events, as soon as they are reported" },
                NotificationChannel(FOLLOWED, "Words you follow", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "New stories that mention a word you follow" },
                NotificationChannel(BRIEFING, "Morning briefing", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "The top stories, once a day" },
                NotificationChannel(QUIET, "During quiet hours", NotificationManager.IMPORTANCE_LOW).apply { description = "Alerts at night, without sound" },
                NotificationChannel(WIRE, "Live connection", NotificationManager.IMPORTANCE_LOW).apply { description = "Shown while instant alerts are on"; setShowBadge(false) },
                NotificationChannel(UPDATED, "App updates", NotificationManager.IMPORTANCE_LOW).apply { description = "When a new version has been installed"; setShowBadge(false) },
            ),
        )
    }

    /** Called with stories that were not on the phone before. They arrive in bursts, so the decision waits a moment. */
    fun onFresh(stories: List<Story>) {
        synchronized(pending) { stories.forEach { pending[it.id] = it } }
        soon?.cancel()
        soon = scope.launch {
            delay(1500)
            review()
        }
    }

    suspend fun review() = lock.withLock {
        val fresh = synchronized(pending) { pending.values.toList().also { pending.clear() } }
        val p = prefs.now
        if (fresh.isEmpty() || !p.welcomed || !p.breaking && p.keywords.isEmpty()) return@withLock
        withContext(Dispatchers.Default) {
            val now = System.currentTimeMillis()
            val ids = fresh.mapTo(HashSet()) { it.id }
            val edition = repository.editionNow()
            val sent = repository.store.sentSince(now - DAY).toMutableList()
            val announced = HashSet<Long>()

            if (p.breaking) edition.breaking.asSequence()
                .filter { cluster -> cluster.stories.any { it.id in ids } && now - cluster.newest < 2 * HOUR }
                .filter { cluster -> cluster.stories.none { story -> sent.any { Clusters.alike(it, story.title) } } }
                .take(2).toList()
                .forEach { cluster ->
                    announce(cluster.stories.firstOrNull { it.breaking && it.id in ids } ?: cluster.lead, BREAKING, if (cluster.breaking) "Breaking" else "${cluster.sources.size} outlets reporting", now)
                    announced += cluster.stories.map { it.id }
                    sent += cluster.lead.title
                }

            if (p.keywords.isNotEmpty()) edition.stories.asSequence()
                .filter { it.id in ids && it.id !in announced && now - it.time < 6 * HOUR }
                .mapNotNull { story -> p.keywords.firstOrNull { mentions(story, it) }?.let { story to it } }
                .filter { (story, _) -> sent.none { Clusters.alike(it, story.title) } }
                .distinctBy { (_, word) -> word }.take(3).toList()
                .forEach { (story, word) -> announce(story, FOLLOWED, word, now) }
        }
    }

    private suspend fun announce(story: Story, channel: String, label: String, now: Long) {
        repository.store.remember(story.title, now)
        if (visible) {
            if (channel == BREAKING) banners.emit(story)
        } else post(story, channel, label)
    }

    suspend fun briefing() {
        val top = (repository.edition.value ?: repository.editionNow()).briefing
        if (top.isEmpty() || visible) return
        val lines = NotificationCompat.InboxStyle().also { style -> top.take(5).forEach { style.addLine("•  " + it.lead.title) } }
        show(
            BRIEFING.hashCode(),
            NotificationCompat.Builder(context, BRIEFING).setContentTitle("Your morning briefing").setContentText(top[0].lead.title).setStyle(lines)
                .setContentIntent(open("briefing", BRIEFING.hashCode()) { putExtra(MainActivity.BRIEFING, LongArray(top.size) { top[it].lead.id }) }),
        )
    }

    /** Says that the app was updated, unless it is already open again. */
    fun updated(version: String) {
        if (visible) return
        show(
            UPDATED.hashCode(),
            NotificationCompat.Builder(context, UPDATED).setContentTitle("Meridian is up to date").setContentText("Version $version is installed. Tap to open.")
                .setContentIntent(open("updated", UPDATED.hashCode())),
        )
    }

    fun updateSeen() = manager.cancel(UPDATED.hashCode())

    private suspend fun post(story: Story, wanted: String, label: String) {
        val channel = if (prefs.now.isQuiet(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))) QUIET else wanted
        val picture = if (prefs.now.saver) null else picture(story.image)
        val style = if (picture != null) NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as Bitmap?).setSummaryText(story.title)
        else NotificationCompat.BigTextStyle().bigText(story.title + if (story.summary.isEmpty()) "" else "\n\n" + story.summary)
        val save = PendingIntent.getBroadcast(
            context, story.id.toInt(), Intent(context, ActionReceiver::class.java).setAction(ActionReceiver.SAVE).putExtra(MainActivity.STORY, story.id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        show(
            story.id.toInt(),
            NotificationCompat.Builder(context, channel)
                .setContentTitle("$label · ${Catalog.find(story.source)?.name.orEmpty()}")
                .setContentText(story.title).setStyle(style).setLargeIcon(picture)
                .setWhen(story.time).setShowWhen(true)
                .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                .setPriority(if (channel == BREAKING) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(open("story/${story.id}", story.id.toInt()) { putExtra(MainActivity.STORY, story.id) })
                .addAction(0, "Save for later", save),
        )
    }

    @SuppressLint("MissingPermission") // checked by areNotificationsEnabled
    private fun show(id: Int, builder: NotificationCompat.Builder) {
        if (!manager.areNotificationsEnabled()) return
        manager.notify(id, builder.setSmallIcon(R.drawable.ic_stat).setColor(0xFFB47A17.toInt()).setAutoCancel(true).build())
    }

    fun service(): Notification = NotificationCompat.Builder(context, WIRE).setSmallIcon(R.drawable.ic_stat).setContentTitle("Instant alerts are on")
        .setContentText("Connected to the live wire").setOngoing(true).setShowWhen(false).setSilent(true).setContentIntent(open("home", 0))
        .addAction(
            0, "Turn off",
            PendingIntent.getBroadcast(context, 1, Intent(context, ActionReceiver::class.java).setAction(ActionReceiver.STOP), PendingIntent.FLAG_IMMUTABLE),
        ).build()

    /** Opens the app at what [fill] adds. The address only keeps the intents of different notifications apart. */
    private fun open(address: String, code: Int, fill: Intent.() -> Unit = {}): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .setAction(Intent.ACTION_VIEW).setData(Uri.parse("meridian://$address")).apply(fill)
        return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private suspend fun picture(url: String?): Bitmap? = if (url == null) null else withTimeoutOrNull(8000) {
        val request = ImageRequest.Builder(context).data(url).size(1000, 500).allowHardware(false).build()
        (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }

    companion object {
        const val BREAKING = "breaking"
        const val FOLLOWED = "followed"
        const val BRIEFING = "briefing"
        const val QUIET = "quiet"
        const val WIRE = "wire"
        const val UPDATED = "updated"

        /** Whole words only, so "Iran" doesn't match "Tirana". */
        fun mentions(story: Story, phrase: String): Boolean {
            val text = story.title + " " + story.summary
            var from = 0
            while (true) {
                val at = text.indexOf(phrase, from, ignoreCase = true)
                if (at < 0) return false
                val before = text.getOrNull(at - 1)
                val after = text.getOrNull(at + phrase.length)
                if ((before == null || !before.isLetterOrDigit()) && (after == null || !after.isLetterOrDigit())) return true
                from = at + 1
            }
        }
    }
}
