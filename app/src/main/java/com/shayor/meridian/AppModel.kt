package com.shayor.meridian

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shayor.meridian.alerts.Schedule
import com.shayor.meridian.data.*
import com.shayor.meridian.ui.Navigator
import com.shayor.meridian.ui.Page
import com.shayor.meridian.ui.kit.Refreshed
import com.shayor.meridian.ui.kit.Sky
import com.shayor.meridian.ui.kit.Tone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

/** A short message at the top of the screen. With a [story] it is an alert, and tapping it opens the story. */
data class Notice(val text: String, val story: Story? = null, val key: Long = System.nanoTime())

@Stable
class AppModel(app: Application) : AndroidViewModel(app) {
    private val meridian = app as MeridianApp
    val repository = meridian.repository
    val updater = meridian.updater
    private val store = meridian.prefs
    val prefs: StateFlow<Prefs> = store.flow
    val navigator = Navigator()
    val sky = Sky()
    val speaker = Speaker(app) { notice = Notice(it) }
    var notice by mutableStateOf<Notice?>(null)
    /** Videos begin silent. Once the reader has turned the sound on, it stays on until the app is closed. */
    var sound by mutableStateOf(false)

    /** Marks the reader has just made. They show at once, before the next edition carries them. */
    private val saves = mutableStateMapOf<Long, Boolean>()
    private val reads = mutableStateMapOf<Long, Boolean>()
    private var filling: Job? = null

    val saved: StateFlow<List<Story>?> = kept { repository.store.saved() }
    val history: StateFlow<List<Story>?> = kept { repository.store.history() }

    private fun kept(read: () -> List<Story>) =
        repository.edition.map { read() }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    init {
        viewModelScope.launch { meridian.alerts.banner.collect { notice = Notice(it.title, it) } }
        if (store.now.welcomed) Schedule.apply(app, store.now)
        viewModelScope.launch {
            if (updater.justUpdated()) {
                meridian.alerts.updateSeen()
                notice = Notice("Updated to version ${updater.version}")
            }
        }
    }

    fun isSaved(story: Story) = saves[story.id] ?: story.saved
    fun isRead(story: Story) = reads[story.id] ?: story.read

    /** Refreshes and says what came of it. Slow outlets go on loading in the background instead of keeping the reader waiting. */
    suspend fun refresh(): Refreshed {
        val work = viewModelScope.async { if (repository.refresh() < 0) repository.refreshing.first { !it } } // one may be under way already
        val done = withTimeoutOrNull(8000) { work.await(); true } ?: false
        val fresh = repository.arrived
        return when {
            fresh > 0 -> Refreshed(if (fresh == 1) "1 new story" else "$fresh new stories")
            !done -> Refreshed("Still checking")
            repository.offline.value -> Refreshed("No connection", ok = false)
            else -> Refreshed("Up to date")
        }
    }

    fun tryAgain() {
        viewModelScope.launch { notice = Notice(refresh().text) }
    }

    /** After a while away the news is out of date, but switching back and forth shouldn't load it every time. */
    fun returned() {
        if (store.now.welcomed && System.currentTimeMillis() - repository.refreshedAt > 5 * MINUTE) viewModelScope.launch { repository.refresh() }
    }

    fun open(story: Story, from: Rect? = null) {
        if (story.video != null) {
            // The other videos follow it, so the reader can go on to them.
            val all = repository.edition.value?.videos.orEmpty()
            navigator.open(Page.Videos(if (all.any { it.id == story.id }) all else listOf(story) + all, story.id), from)
            return
        }
        if (!store.now.reader) {
            read(story)
            browse(story.url)
        } else navigator.open(Page.Article(story), from)
    }

    fun openById(id: Long) {
        viewModelScope.launch { repository.story(id)?.let { if (it.video != null) open(it) else navigator.open(Page.Article(it), null) } }
    }

    fun read(story: Story) {
        if (reads.put(story.id, true) != true) viewModelScope.launch { repository.setRead(story) }
    }

    fun toggleSaved(story: Story) {
        val saved = !isSaved(story)
        saves[story.id] = saved
        meridian.scope.launch { repository.setSaved(story, saved) } // outlives the screen, so the text is still fetched
    }

    fun clearHistory() {
        reads.clear()
        viewModelScope.launch { repository.clearHistory() }
    }

    /** Changes a setting, and whatever runs in the background because of it. */
    fun change(edit: (Prefs) -> Prefs) {
        val before = store.now
        store.update(edit)
        val after = store.now
        if (before.refresh != after.refresh || before.briefing != after.briefing || before.instant != after.instant || !before.welcomed && after.welcomed) Schedule.apply(getApplication(), after)
        val had = before.sources.mapTo(HashSet()) { it.id }
        val has = after.sources.mapTo(HashSet()) { it.id }
        if (had != has) repository.wire.restart()
        if (before.welcomed && !had.containsAll(has)) fillUp()
        if (!before.welcomed && after.welcomed) viewModelScope.launch { repository.refresh() }
    }

    /** Loads the news of sources that were just switched on, once the reader has finished switching. */
    private fun fillUp() {
        filling?.cancel()
        filling = viewModelScope.launch {
            delay(1200)
            repository.refreshing.first { !it } // a round that is already under way doesn't know the new ones
            repository.refresh()
        }
    }

    fun search(query: String) = repository.store.search(query)

    fun remember(query: String) = change { it.copy(searches = (listOf(query.trim()) + it.searches.filter { old -> !old.equals(query.trim(), true) }).take(8)) }

    fun follow(word: String) {
        change { p -> if (p.keywords.any { it.equals(word, true) }) p else p.copy(keywords = p.keywords + word) }
        notice = Notice("You'll be told about “$word”")
    }

    fun share(story: Story) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, story.title).putExtra(Intent.EXTRA_TEXT, "${story.title}\n${story.url}")
        getApplication<Application>().startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun browse(url: String) {
        val app = getApplication<Application>()
        val tab = CustomTabsIntent.Builder().setShowTitle(true)
            .setDefaultColorSchemeParams(CustomTabColorSchemeParams.Builder().setToolbarColor(Tone.Ground.toArgb()).build()).build()
        tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { tab.launchUrl(app, Uri.parse(url)) }.onFailure { notice = Notice("No browser to open this with") }
    }

    /** Whether pictures may be loaded, given the reader's data saver. */
    fun mayLoadPictures(saver: Boolean): Boolean = !saver || !(getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered

    override fun onCleared() = speaker.close()
}

/** Reads an article aloud, paragraph by paragraph, and knows which one it is on. */
@Stable
class Speaker(private val context: Context, private val complain: (String) -> Unit) {
    /** The story being read, and the index of the current part in its text. */
    var story by mutableStateOf<Long?>(null)
        private set
    var part by mutableIntStateOf(-1)
        private set
    private var engine: TextToSpeech? = null

    fun start(id: Long, lang: Lang, parts: List<Pair<Int, String>>) {
        stop()
        story = id
        val ready = engine
        if (ready != null) speak(ready, id, lang, parts)
        else engine = TextToSpeech(context) { status ->
            val made = engine
            if (status == TextToSpeech.SUCCESS && made != null) speak(made, id, lang, parts)
            else {
                story = null
                engine = null
                complain("This phone has no voice to read with")
            }
        }
    }

    private fun speak(engine: TextToSpeech, id: Long, lang: Lang, parts: List<Pair<Int, String>>) {
        if (story != id) return
        val locale = if (lang == Lang.Bangla) Locale.forLanguageTag("bn-BD") else Locale.getDefault().takeIf { it.language == "en" } ?: Locale.US
        if (engine.setLanguage(locale) < TextToSpeech.LANG_AVAILABLE) {
            story = null
            complain("This phone has no ${lang.label} voice installed")
            return
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utterance: String) {
                if (utterance.substringBefore('/') == "$id") part = utterance.substringAfter('/').toInt()
            }

            override fun onDone(utterance: String) {
                if (utterance == "$id/${parts.last().first}") finish(id)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utterance: String) = finish(id)
        })
        parts.forEach { (index, text) -> engine.speak(text.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_ADD, null, "$id/$index") }
    }

    private fun finish(id: Long) {
        if (story != id) return
        story = null
        part = -1
    }

    fun stop() {
        story = null
        part = -1
        engine?.stop()
    }

    fun close() {
        stop()
        engine?.shutdown()
        engine = null
    }
}
