package com.shayor.meridian.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.meridian.data.*
import com.shayor.meridian.ui.*
import com.shayor.meridian.ui.kit.*
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** A page per topic. The chosen chip and the colour of the light behind the app follow the swipe. */
@Composable
fun TopicsScreen(active: Boolean) {
    val model = LocalModel.current
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    val refreshing by model.repository.refreshing.collectAsStateWithLifecycle()
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val topics = remember(prefs.topics) { Topic.pages.filter { it in prefs.topics } }
    if (topics.isEmpty()) {
        Empty(Line.Topics, "No topics chosen", "Pick the subjects you care about in settings.", Modifier.padding(top = 120.dp)) { Button("Open settings") { model.navigator.open(Page.Settings) } }
        return
    }
    val pager = rememberPagerState { topics.size }
    LaunchedEffect(active, topics) {
        model.sky.tint = if (!active) null else ({
            val at = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, topics.size - 1f)
            val a = floor(at).toInt()
            lerp(Tone.of(topics[a]), Tone.of(topics[ceil(at).toInt()]), at - a)
        })
    }
    Column(Modifier.fillMaxSize().padding(top = statusBar() + 6.dp)) {
        TopicTabs(topics, pager) { edition?.topics?.get(it)?.size ?: 0 }
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { topics[it].name }) { page ->
            val clusters = edition?.topics?.get(topics[page]).orEmpty()
            PullToRefresh(model::refresh, 0.dp, Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), PaddingValues(14.dp, 8.dp, 14.dp, dockPadding()), verticalArrangement = Arrangement.spacedBy(10.dp), cacheWindow = Near) {
                    if (clusters.isEmpty()) {
                        if (refreshing || edition == null) items(6) { RowBones() }
                        else item { Empty(Line.Topics, "Nothing about ${topics[page].label.lowercase()} yet", "Pull down to refresh, or switch on more sources in settings.") }
                    }
                    itemsIndexed(clusters, { _, it -> it.key }, { i, it -> if (i % 7 == 0 && it.lead.image != null) "lead" else "row" }) { i, cluster ->
                        if (i % 7 == 0 && cluster.lead.image != null) LeadCard(cluster) else StoryRow(cluster)
                    }
                }
            }
        }
    }
}

/** The topics as a row of glass chips. A drop of ink lies under the current one and flows to the next with the finger. */
@Composable
private fun TopicTabs(topics: List<Topic>, pager: PagerState, count: (Topic) -> Int) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val widths = remember(topics) { IntArray(topics.size) }
    var viewport by remember { mutableIntStateOf(0) }
    val edge = with(LocalDensity.current) { EDGE.roundToPx() }
    LaunchedEffect(pager, topics) {
        // Keeps the current name in the middle, moving with the finger.
        snapshotFlow { pager.currentPage + pager.currentPageOffsetFraction }.collect { raw ->
            val at = raw.coerceIn(0f, topics.size - 1f)
            val a = floor(at).toInt()
            val b = ceil(at).toInt()
            fun middle(i: Int) = widths.take(i).sum() + widths[i] / 2f
            scroll.scrollTo((lerp(middle(a), middle(b), at - a) - viewport / 2f).toInt().coerceAtLeast(0))
        }
    }
    Row(
        Modifier.fillMaxWidth().onSizeChanged { viewport = it.width - 2 * edge }.horizontalScroll(scroll).padding(horizontal = EDGE).drawBehind {
            val gap = 3.5.dp.toPx()
            val height = 38.dp.toPx()
            val y = (size.height - height) / 2
            fun left(i: Int) = widths.take(i).sum() + gap
            fun right(i: Int) = widths.take(i + 1).sum() - gap
            for (i in topics.indices) {
                val width = right(i) - left(i)
                pill(Offset(left(i), y), Size(width, height), 0f)
            }
            val at = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, topics.size - 1f)
            val a = floor(at).toInt()
            val b = ceil(at).toInt()
            val part = at - a
            // The front edge leaves first and the back edge follows, so the ink stretches on its way.
            val from = lerp(left(a), left(b), Motion.InOut.transform(((part - 0.2f) / 0.8f).coerceIn(0f, 1f)))
            val to = lerp(right(a), right(b), Motion.InOut.transform((part / 0.8f).coerceIn(0f, 1f)))
            pill(Offset(from, y), Size(to - from, height), 1f)
        },
    ) {
        topics.forEachIndexed { i, topic ->
            fun near() = (1f - abs(pager.currentPage + pager.currentPageOffsetFraction - i)).coerceIn(0f, 1f)
            Row(
                Modifier.onSizeChanged { widths[i] = it.width }.pressable(role = Role.Tab) { scope.launch { pager.animateScrollToPage(i) } }.semantics(mergeDescendants = true) { selected = pager.currentPage == i }
                    .height(52.dp).padding(horizontal = 19.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                TintedLabel(topic.label, style = Type.Label) { lerp(Tone.Muted, Tone.OnPicked, near()) }
                val number = count(topic)
                if (number > 0) TintedLabel("$number", Modifier.clearAndSetSemantics { }, Type.Meta) { lerp(Tone.Faint, Tone.PickedMark, near()) }
            }
        }
    }
}

private val EDGE = 10.dp

/** Posts of verified newsrooms, in the second they are published. */
@Composable
fun LiveScreen() {
    val model = LocalModel.current
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    val refreshing by model.repository.refreshing.collectAsStateWithLifecycle()
    val state by model.repository.wire.state.collectAsStateWithLifecycle()
    val prefs by model.prefs.collectAsStateWithLifecycle()
    /** 0 is everything, 1 breaking news, 2 videos. */
    var kind by rememberSaveable { mutableIntStateOf(0) }
    val all = edition?.wire.orEmpty()
    val posts = remember(edition, kind) { when (kind) { 1 -> all.filter { it.breaking }; 2 -> edition?.videos.orEmpty(); else -> all } }
    val list = rememberLazyListState()
    val rooms = remember(prefs) { prefs.sources.count { it.did != null } }
    val first = posts.firstOrNull()?.id
    LaunchedEffect(first) { if (list.firstVisibleItemIndex <= 3 && !list.isScrollInProgress && list.firstVisibleItemIndex > 0) list.animateScrollToItem(0) }

    PullToRefresh(model::refresh, statusBar() + 4.dp, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(14.dp, statusBar() + 14.dp, 14.dp, dockPadding()), cacheWindow = Near) {
            item("header") {
                Column(Modifier.padding(horizontal = 6.dp).padding(bottom = 14.dp)) {
                    Label("Live wire", Modifier.semantics { heading() }, Type.Title)
                    Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        val live = state == Wire.State.Live
                        Pulse(live) { if (live) Tone.Flare else Tone.Faint }
                        Label(
                            when {
                                rooms == 0 -> "None of your sources post here"
                                live -> "Connected to $rooms verified newsrooms"
                                state == Wire.State.Connecting -> "Connecting to $rooms newsrooms"
                                else -> "Not connected"
                            },
                            style = Type.Meta, color = Tone.Muted,
                        )
                    }
                }
            }
            item("instant") { InstantAlerts(prefs) }
            item("filter") {
                Segments(listOf("Everything", "Breaking", "Videos"), kind, Modifier.fillMaxWidth().padding(vertical = 14.dp)) { kind = it }
            }
            if (posts.isEmpty()) item("empty") {
                if (refreshing) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { repeat(4) { RowBones() } }
                else Empty(Line.Live, if (kind == 1) "No breaking news" else if (kind == 2) "No videos" else "Listening", if (kind == 1) "Nothing has been marked as breaking in the last days." else if (kind == 2) "None of your sources has posted a video in the last days." else "Posts appear here the moment a newsroom publishes them.")
            }
            items(posts, { it.id }, { "post" }) { story -> WireRow(story, Modifier.animateItem(fadeInSpec = Motion.soft(), placementSpec = Motion.soft(), fadeOutSpec = null)) }
        }
    }
}

@Composable
private fun InstantAlerts(prefs: Prefs) {
    val turn = rememberInstantSwitch()
    Row(
        Modifier.fillMaxWidth().pressable(role = Role.Switch) { turn(!prefs.instant) }.semantics { selected = prefs.instant }.card().padding(16.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        IconTile(Line.Flash)
        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
            Label("Instant alerts", style = Type.Large)
            Label("Stay connected when the app is closed, so breaking news reaches you in seconds. Uses a little more battery.", style = Type.Body.copy(fontSize = Type.Label.fontSize), color = Tone.Muted, lines = 4)
        }
        Toggle(prefs.instant)
    }
}

/** Turning alerts on needs permission to notify, which is asked for at that moment and not before. */
@Composable
fun rememberInstantSwitch(): (Boolean) -> Unit {
    val model = LocalModel.current
    val ask = rememberNotificationPermission { model.change { p -> p.copy(instant = true, breaking = true) } }
    return { on -> if (on) ask() else model.change { it.copy(instant = false) } }
}

@Composable
fun rememberNotificationPermission(then: () -> Unit): () -> Unit {
    val model = LocalModel.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) then() else model.notice = com.shayor.meridian.Notice("Allow notifications for Meridian in your phone's settings first")
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    return {
        val allowed = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (allowed || Build.VERSION.SDK_INT < 33) then() else launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** An entry on the line of time that runs down the page. */
@Composable
private fun WireRow(story: Story, modifier: Modifier) {
    val model = LocalModel.current
    val place = rememberPlace()
    val now = Clock.now
    val color = androidx.compose.ui.graphics.Color(Catalog.find(story.source)?.color ?: 0xFF6E7F9C)
    Row(
        modifier.fillMaxWidth().drawBehind {
            val x = 13.dp.toPx()
            drawLine(Tone.Hair.copy(alpha = 0.18f), Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
        },
    ) {
        Box(Modifier.padding(top = 14.dp).width(26.dp), Alignment.TopCenter) { SourceMark(story.source, size = 26.dp) }
        Row(
            Modifier.padding(start = 12.dp, bottom = 10.dp).weight(1f).then(place.modifier).pressable("read") { model.open(story, place.bounds) }.card(Shapes.Row).padding(14.dp),
            Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (story.breaking) BreakingTag()
                    Label(Catalog.find(story.source)?.name.orEmpty(), Modifier.weight(1f, fill = false), Type.Meta)
                    Label(ago(story.time, now), style = Type.Meta, color = Tone.Faint)
                }
                Label(story.title, style = Type.Head, color = if (model.isRead(story)) Tone.Faint else Tone.Ink, lines = 5)
            }
            if (story.video != null) Box(contentAlignment = Alignment.Center) {
                Picture(story.image, story.topic, Modifier.size(82.dp, 124.dp).clip(Shapes.Thumb), Cut.Cover)
                PlayBadge()
            } else if (story.image != null) Picture(story.image, story.topic, Modifier.size(70.dp).clip(Shapes.Thumb))
        }
    }
}

@Composable
fun SavedScreen() {
    val model = LocalModel.current
    var side by rememberSaveable { mutableIntStateOf(0) }
    val saved by model.saved.collectAsStateWithLifecycle()
    val history by model.history.collectAsStateWithLifecycle()
    // A story taken off the list stays until the page is left, so a slip of the finger is easy to undo.
    val shown = if (side == 0) saved else history
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState(), PaddingValues(14.dp, statusBar() + 14.dp, 14.dp, dockPadding()), verticalArrangement = Arrangement.spacedBy(10.dp), cacheWindow = Near) {
        item("header") {
            Column(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(14.dp)) {
                Label(if (side == 0) "Saved" else "History", Modifier.padding(horizontal = 6.dp).semantics { heading() }, Type.Title)
                Segments(listOf("Saved", "History"), side, Modifier.fillMaxWidth()) { side = it }
            }
        }
        if (shown?.isEmpty() == true) item("empty") {
            if (side == 0) Empty(Line.Save, "Nothing saved", "Tap the bookmark on a story. Its text is kept on your phone, so you can read it without a connection.")
            else Empty(Line.Clock, "No history", "Stories you open are listed here. The list never leaves your phone.")
        }
        items(shown.orEmpty(), { it.id }, { "row" }) { StoryRow(it, modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = androidx.compose.animation.core.tween(160))) }
        if (side == 1 && shown?.isNotEmpty() == true) item("clear") { Box(Modifier.fillMaxWidth().padding(top = 8.dp), Alignment.Center) { Button("Clear history", strong = false, onClick = model::clearHistory) } }
    }
}
