package com.shayor.meridian.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.meridian.AppModel
import com.shayor.meridian.data.Story
import com.shayor.meridian.data.ThemeMode
import com.shayor.meridian.ui.kit.*
import com.shayor.meridian.ui.screens.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

sealed interface Page {
    data class Article(val story: Story) : Page
    /** Videos to swipe through, beginning with the one with the id [first]. */
    data class Videos(val stories: List<Story>, val first: Long) : Page
    data class Search(val query: String = "") : Page
    data class Outlet(val id: String) : Page
    /** The stories a morning briefing told about. */
    data class Briefing(val ids: List<Long>) : Page
    data object Sources : Page
    data object Settings : Page
}

/** An open page. It grows out of [origin], the place on screen it was opened from, and shrinks back into it. */
@Stable
class Entry(val page: Page, val key: Int, val origin: Rect?) {
    internal val open = Animatable(0f)
    var closing by mutableStateOf(false)
        internal set
    /** Set once the opening has finished, which is the moment for heavier content to appear. */
    var settled by mutableStateOf(false)
        internal set
}

@Stable
class Navigator {
    private var nextKey = 1
    val entries = mutableStateListOf<Entry>()
    val top get() = entries.lastOrNull { !it.closing }

    fun open(page: Page, from: Rect? = null) {
        if (top?.page == page) return // a double tap must not open the same page twice
        entries += Entry(page, nextKey++, from)
    }

    fun back() {
        top?.closing = true
    }

    internal fun remove(entry: Entry) {
        entries.remove(entry)
    }
}

val LocalModel = staticCompositionLocalOf<AppModel> { error("No model") }

private class Tab(val label: String, val icon: String)

private val tabs = listOf(Tab("Today", Line.Today), Tab("Topics", Line.Topics), Tab("Live", Line.Live), Tab("Saved", Line.Save))

@Composable
fun Shell(model: AppModel, onTheme: (ThemeMode) -> Unit) {
    val horizon = remember { Horizon() }
    val prefs by model.prefs.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            Clock.now = System.currentTimeMillis()
        }
    }
    CompositionLocalProvider(LocalModel provides model, LocalSaver provides prefs.saver) {
        HorizonHost(horizon) {
            Box(Modifier.fillMaxSize().drawBehind { drawRect(Tone.Ground) }) {
                if (!prefs.welcomed) {
                    Backdrop(rememberSkyPainter(model.sky))
                    WelcomeScreen()
                } else {
                    Home(model)
                    Pages(model, setTheme = { mode -> horizon.cross { model.change { it.copy(theme = mode) }; onTheme(mode) } })
                }
                NoticeBar(model, Modifier.align(Alignment.TopCenter))
            }
        }
    }
}

@Composable
private fun Home(model: AppModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val visited = remember { mutableStateListOf(tab) }
    val entries = model.navigator.entries
    val covered by remember { derivedStateOf { entries.any { it.settled && !it.closing && it.open.value > 0.999f } } }
    val haptic = LocalHapticFeedback.current

    // Back on another tab leads to Today before it leaves the app.
    PredictiveBackHandler(enabled = tab != 0 && model.navigator.top == null) { events ->
        events.collect { }
        tab = 0
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer {
                // The home screen steps back a little while a page opens over it.
                val t = entries.maxOfOrNull { it.open.value }?.coerceIn(0f, 1f) ?: 0f
                scaleX = 1f - 0.05f * t
                scaleY = scaleX
            }
            .drawWithContent { if (!covered) drawContent() }
            .then(if (entries.isNotEmpty()) Modifier.clearAndSetSemantics { } else Modifier),
    ) {
        val painter = rememberSkyPainter(model.sky)
        Backdrop(painter)
        for (index in tabs.indices) if (index in visited || index == tab) key(index) {
            TabPane(index == tab) {
                when (index) {
                    0 -> TodayScreen(painter, { tab == 0 && entries.isEmpty() }, { tab != 0 || covered })
                    1 -> TopicsScreen(active = tab == 1)
                    2 -> LiveScreen()
                    else -> SavedScreen()
                }
            }
        }
        if (tab > 1) SkyFade(painter, statusBar() + 14.dp) // Topics has its names up there, and Today its ticker
        Dock(tab, Modifier.align(Alignment.BottomCenter)) {
            if (it != tab) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
            if (it !in visited) visited += it
            tab = it
        }
    }
}

/** Tabs stay composed, so going back to one costs nothing and keeps its place. A hidden one is not even placed. */
@Composable
private fun TabPane(shown: Boolean, content: @Composable BoxScope.() -> Unit) {
    val at = remember { Animatable(0f) }
    LaunchedEffect(shown) {
        if (shown) {
            withFrameNanos { } // the first composition of a tab happens before its entrance, not during it
            at.animateTo(1f, tween(420, easing = Motion.Out))
        } else at.animateTo(0f, tween(130))
    }
    val present by remember { derivedStateOf { at.value > 0f } }
    Box(
        Modifier.fillMaxSize()
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) { if (present || shown) placeable.place(0, 0) }
            }
            .graphicsLayer {
                alpha = at.value
                translationY = if (shown) (1 - at.value) * 26.dp.toPx() else 0f
            }
            .then(if (shown) Modifier else Modifier.clearAndSetSemantics { }),
        Alignment.TopCenter,
    ) { Box(Modifier.widthIn(max = 640.dp).fillMaxSize(), content = content) }
}

/**
 * The tab bar. A short horizon on its upper edge glides to the chosen tab and sheds a little light below it. Every tab keeps
 * its place and its name, so moving only draws: nothing is measured or composed on the way.
 */
@Composable
private fun Dock(selected: Int, modifier: Modifier, onSelect: (Int) -> Unit) {
    val lead = animateFloatAsState(selected.toFloat(), spring(dampingRatio = 0.9f, stiffness = 480f), label = "lead")
    val trail = animateFloatAsState(selected.toFloat(), spring(dampingRatio = 1f, stiffness = 240f), label = "trail")
    fun nearness(i: Int) = (1f - abs(lead.value - i)).coerceIn(0f, 1f)
    Row(
        modifier.navigationBarsPadding().padding(bottom = 10.dp).floating(Shapes.Bar).padding(horizontal = 8.dp).drawWithCache {
            val cell = size.width / tabs.size
            val reach = 40.dp.toPx()
            val half = 11.dp.toPx()
            val light = Brush.radialGradient(listOf(Tone.Gold.copy(alpha = 0.42f), Tone.Gold.copy(alpha = 0f)), Offset.Zero, reach)
            onDrawBehind {
                val from = (minOf(lead.value, trail.value) + 0.5f) * cell - half
                val to = (maxOf(lead.value, trail.value) + 0.5f) * cell + half
                translate((from + to) / 2, 0f) { drawRect(light, Offset(-reach, 0f), Size(reach * 2, reach)) }
                drawLine(Tone.GoldLine, Offset(from, 1.dp.toPx()), Offset(to, 1.dp.toPx()), 2.5.dp.toPx(), StrokeCap.Round)
            }
        },
    ) {
        tabs.forEachIndexed { i, tab ->
            Column(
                Modifier.pressable(role = Role.Tab) { onSelect(i) }.semantics { this.selected = i == selected; contentDescription = tab.label }.size(76.dp, 62.dp),
                Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Glyph(tab.icon, size = 23.dp, weight = 1.6f) { lerp(Tone.Faint, Tone.Ink, nearness(i)) }
                TintedLabel(tab.label, Modifier.clearAndSetSemantics { }, Type.Tiny) { lerp(Tone.Faint, Tone.Ink, nearness(i)) }
            }
        }
    }
}

/** Clips a page to the part that is showing while it grows. [height] and [corner] are in the page's own, unscaled pixels. */
private class Window(private val height: Float, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        if (corner < 0.5f && height >= size.height) Outline.Rectangle(Rect(Offset.Zero, size)) else Outline.Rounded(RoundRect(0f, 0f, size.width, height, CornerRadius(corner)))
}

@Composable
private fun Pages(model: AppModel, setTheme: (ThemeMode) -> Unit) {
    val navigator = model.navigator
    val scope = rememberCoroutineScope()
    PredictiveBackHandler(enabled = navigator.top != null) { events ->
        val entry = navigator.top ?: return@PredictiveBackHandler
        try {
            events.collect { entry.open.snapTo(1f - 0.16f * Motion.Out.transform(it.progress)) }
            entry.closing = true
        } catch (e: CancellationException) {
            scope.launch { entry.open.animateTo(1f, Motion.settle()) }
            throw e
        }
    }
    for ((index, entry) in navigator.entries.withIndex()) key(entry.key) {
        LaunchedEffect(entry.closing) {
            if (entry.closing) {
                entry.open.animateTo(0f, spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = 0.002f))
                navigator.remove(entry)
            } else {
                withFrameNanos { } // composed and measured in one frame, moving from the next
                entry.open.animateTo(1f, spring(dampingRatio = 1f, stiffness = 300f, visibilityThreshold = 0.001f))
                entry.settled = true
            }
        }
        val hidden by remember(index) { derivedStateOf { navigator.entries.drop(index + 1).any { it.settled && !it.closing && it.open.value > 0.999f } } }
        PageFrame(entry, hidden, last = index == navigator.entries.lastIndex) {
            when (val page = entry.page) {
                is Page.Article -> ArticleScreen(page.story, entry)
                is Page.Videos -> VideoScreen(page.stories, page.stories.indexOfFirst { it.id == page.first }.coerceAtLeast(0), entry)
                is Page.Search -> SearchScreen(page.query)
                is Page.Outlet -> OutletScreen(page.id)
                is Page.Briefing -> BriefingScreen(page.ids)
                Page.Sources -> SourcesScreen()
                Page.Settings -> SettingsScreen(setTheme)
            }
        }
    }
}

/**
 * Opens a page out of the card it belongs to. The page is laid out once at full size and then only moved, scaled and
 * clipped by the graphics chip, so opening costs the same however long the article is.
 */
@Composable
private fun PageFrame(entry: Entry, hidden: Boolean, last: Boolean, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .drawBehind { if (!hidden) drawRect(Color.Black, alpha = 0.32f * entry.open.value.coerceIn(0f, 1f)) }
            .graphicsLayer {
                val t = entry.open.value.coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(0f, 0f)
                val from = entry.origin
                if (from != null && from.width > 0f) {
                    val scale = lerp(from.width / size.width, 1f, t)
                    scaleX = scale
                    scaleY = scale
                    translationX = lerp(from.left, 0f, t)
                    translationY = lerp(from.top, 0f, t)
                    shape = Window(lerp(from.height, size.height, t) / scale, 30.dp.toPx() * ((1 - t) * 6).coerceAtMost(1f) / scale)
                    alpha = (t * 6f).coerceAtMost(1f)
                } else {
                    val scale = lerp(0.92f, 1f, t)
                    scaleX = scale
                    scaleY = scale
                    translationX = size.width * (1 - scale) / 2
                    translationY = size.height * (1 - scale) / 2 + (1 - t) * 60.dp.toPx()
                    shape = Window(size.height, 40.dp.toPx() * ((1 - t) * 6).coerceAtMost(1f))
                    alpha = (t * 3f).coerceAtMost(1f)
                }
                clip = t < 0.999f
            }
            .drawWithContent {
                if (!hidden) {
                    drawRect(Brush.verticalGradient(Tone.Base))
                    drawContent()
                }
            }
            .pointerInput(Unit) { } // touches must not reach what lies below
            .then(if (last) Modifier else Modifier.clearAndSetSemantics { }),
        Alignment.TopCenter,
    ) { Box((if (entry.page is Page.Article) Modifier.widthIn(max = 720.dp) else Modifier).fillMaxSize()) { content() } }
}

@Composable
private fun NoticeBar(model: AppModel, modifier: Modifier) {
    val notice = model.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(if (notice.story != null) 7000 else 2600)
            if (model.notice === notice) model.notice = null
        }
    }
    AnimatedContent(
        notice, modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
        transitionSpec = {
            (slideInVertically(Motion.soft()) { -it - 120 } + fadeIn(tween(160))) togetherWith (slideOutVertically(tween(260, easing = Motion.InOut)) { -it - 120 } + fadeOut(tween(220)))
        },
        contentAlignment = Alignment.TopCenter, label = "notice",
    ) { shown ->
        if (shown == null) return@AnimatedContent
        val alert = shown.story != null
        Row(
            Modifier.widthIn(max = 520.dp).then(if (alert) Modifier.fillMaxWidth() else Modifier)
                .pressable { model.notice = null; shown.story?.let { model.open(it) } }.semantics { liveRegion = if (alert) LiveRegionMode.Assertive else LiveRegionMode.Polite }
                .shadow(16.dp, RoundedCornerShape(26.dp)).background(if (alert) Tone.Flare else Tone.Ink, RoundedCornerShape(26.dp)).heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 12.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            val ink = if (alert) Tone.OnFlare else Tone.OnInk
            if (alert) Pulse(true) { ink }
            Label(shown.text, style = if (alert) Type.Head else Type.Label, color = ink, lines = 3)
        }
    }
}
