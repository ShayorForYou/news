package com.shayor.meridian.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.meridian.data.*
import com.shayor.meridian.ui.*
import com.shayor.meridian.ui.kit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.abs

@Composable
fun statusBar(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

/** Room for the tab bar below the last item. */
@Composable
fun dockPadding(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 92.dp

/** How many stories the page shows before the reader asks for more. */
private const val FIRST = 8
/** How many of them stand above the videos. Even, as there are two in a line. */
private const val ABOVE = 4
private const val HEADLINES = 10

/** [active] while this tab is in front and nothing lies over it, [away] while the reader can't see it at all. */
@Composable
fun TodayScreen(painter: SkyPainter, active: () -> Boolean, away: () -> Boolean) {
    val model = LocalModel.current
    val newest by model.repository.edition.collectAsStateWithLifecycle()
    val refreshing by model.repository.refreshing.collectAsStateWithLifecycle()
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val grid = rememberLazyGridState()
    // New stories never move the page under the reader's eyes: they wait until it is at its top, or out of sight.
    var shown by remember { mutableStateOf(newest) }
    LaunchedEffect(newest) {
        if (shown?.clusters?.isNotEmpty() == true) snapshotFlow { away() || grid.firstVisibleItemIndex <= 1 && !grid.isScrollInProgress }.first { it }
        shown = newest
    }
    val edition = shown ?: Edition()
    val waiting = edition.clusters.isEmpty() && (refreshing || newest == null || newest !== shown)
    val latest = remember(edition, prefs.topics) {
        val above = edition.briefing.mapTo(HashSet()) { it.key }
        edition.clusters.filter { it.key !in above && it.lead.video == null && (it.lead.topic == Topic.General || it.lead.topic in prefs.topics) }.take(140)
    }
    // The ticker moves nothing on the page, so it always has the newest. They are picked away from the main thread.
    val headlines by produceState(Headlines(), newest, prefs.topics) { newest?.let { value = withContext(Dispatchers.Default) { headlines(it, prefs.topics) } } }
    var count by rememberSaveable { mutableIntStateOf(FIRST) }
    var rounds by remember { mutableIntStateOf(0) }

    val ticking = waiting || headlines.clusters.isNotEmpty()
    val top = statusBar()
    // How far below the clock the ticker stands, in pixels. It moves with the page until it is at the top, and stays there.
    val drop = remember(grid, top) {
        { density: Density ->
            val info = grid.layoutInfo
            val place = info.visibleItemsInfo.firstOrNull { it.key == TICKER }
            with(density) { if (place == null) 0f else (place.offset.y - info.viewportStartOffset + GAP.toPx() - top.toPx()).coerceAtLeast(0f) }
        }
    }
    // From 0, moving with the page, to 1, shortly before it stops. Then the sky above it closes, so nothing shows between it and the clock.
    val closed = { density: Density -> with(density) { if (!ticking) 0f else (1f - (drop(density) - 14.dp.toPx()) / 34.dp.toPx()).coerceIn(0f, 1f) } }

    PullToRefresh({ model.refresh().also { rounds++ } }, statusBar() + 4.dp, Modifier.fillMaxSize()) { shift ->
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), grid, PaddingValues(top = statusBar() + 10.dp, bottom = dockPadding()), cacheWindow = Near) {
            wide("header") { Header(refreshing) }
            if (ticking) wide(TICKER) { Spacer(Modifier.padding(vertical = GAP).height(TickerHeight)) } // its place, where the page is at the top
            if (edition.briefing.isNotEmpty()) wide("hero") { Hero(edition.briefing, rounds) }
            if (waiting) {
                wide("bones") { Box(Modifier.padding(horizontal = 14.dp).padding(bottom = 32.dp).fillMaxWidth().height(heroHeight()).background(Tone.Well, Shapes.Hero)) }
                items(4, { "bones$it" }, contentType = { "bones" }) { MiniBones(Modifier.column(it)) }
            } else if (edition.clusters.isEmpty()) wide("empty") {
                Empty(Line.Cloud, "Nothing here yet", "Check your connection and try again, or switch on more sources.") { Button("Try again", onClick = model::tryAgain) }
            }
            cards(latest.take(ABOVE))
            if (edition.videos.isNotEmpty()) wide("videos") { VideoRow(edition.videos, Modifier.padding(bottom = 22.dp)) }
            cards(latest.take(count).drop(ABOVE))
            if (latest.size > count) wide("more") { Box(Modifier.fillMaxWidth().padding(top = 8.dp), Alignment.Center) { Chip("Show more") { count += 20 } } }
        }
        SkyFade(painter, top + 14.dp, Modifier.graphicsLayer { alpha = 1f - closed(this) }, shift)
        SkyFade(painter, top / 0.62f, Modifier.graphicsLayer { alpha = closed(this) }, shift) // solid down to the ticker
        // Only its layer moves, and the page can be scrolled by it like by anything else.
        if (ticking) Ticker(
            headlines.clusters, headlines.urgent,
            Modifier.graphicsLayer { translationY = top.toPx() + drop(this) }.scrollable(grid, Orientation.Vertical, reverseDirection = true), active,
        )
    }
}

private const val TICKER = "ticker"
private val GAP = 14.dp

/** What the ticker says, and which of it is breaking. */
private class Headlines(val clusters: List<Cluster> = emptyList(), val urgent: Set<Long> = emptySet())

/** Breaking news first, then the newest that isn't among the large pictures anyway. */
private fun headlines(edition: Edition, topics: Set<Topic>): Headlines {
    val above = edition.briefing.mapTo(HashSet()) { it.key }
    val rest = edition.clusters.filter { it.key !in above && it.lead.video == null && (it.lead.topic == Topic.General || it.lead.topic in topics) }.sortedByDescending { it.newest }
    return Headlines((edition.breaking.take(4) + rest).distinctBy { it.key }.take(HEADLINES), edition.breaking.mapTo(HashSet()) { it.key })
}

private fun LazyGridScope.wide(key: String, content: @Composable LazyGridItemScope.() -> Unit) = item(key, { GridItemSpan(maxLineSpan) }, key, content)

private fun LazyGridScope.cards(clusters: List<Cluster>) = itemsIndexed(clusters, { _, it -> it.key }, contentType = { _, _ -> "card" }) { i, cluster ->
    MiniCard(cluster, Modifier.animateItem(placementSpec = Motion.settle(), fadeOutSpec = null).column(i))
}

/** The margins of a card in the left or the right column. */
private fun Modifier.column(index: Int) = if (index % 2 == 0) padding(start = 14.dp, end = 5.dp, bottom = 10.dp) else padding(start = 5.dp, end = 14.dp, bottom = 10.dp)

@Composable
private fun Header(refreshing: Boolean) {
    val model = LocalModel.current
    val find = rememberPlace()
    val set = rememberPlace()
    Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }, Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
            Mark(refreshing, size = 34.dp)
            Label("Meridian", style = Type.Section)
        }
        IconButton(Line.Search, "Search", find.modifier) { model.navigator.open(Page.Search(), find.bounds) }
        IconButton(Line.Settings, "Settings", set.modifier) { model.navigator.open(Page.Settings, set.bounds) }
    }
}

@Composable
private fun heroHeight(): Dp = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height.toDp() * 0.42f).coerceIn(290.dp, 390.dp) }

/** The stories that matter most, one large picture each. */
@Composable
private fun Hero(newest: List<Cluster>, rounds: Int) {
    // The pictures in the reader's hands don't change. Newer ones come when they are back at the first.
    var clusters by remember { mutableStateOf(newest) }
    val pager = rememberPagerState { clusters.size }
    LaunchedEffect(newest) {
        snapshotFlow { pager.currentPage == 0 && !pager.isScrollInProgress }.first { it }
        clusters = newest
    }
    val seen = remember { intArrayOf(rounds) }
    LaunchedEffect(rounds) {
        // The reader asked for news, so take them to it.
        if (rounds != seen[0] && pager.currentPage != 0) pager.animateScrollToPage(0)
        seen[0] = rounds
    }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.distinctUntilChanged().drop(1).collect { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) } }
    Column {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(heroHeight()), PaddingValues(start = 14.dp, end = 42.dp), pageSpacing = 10.dp, beyondViewportPageCount = 1) { page ->
            clusters.getOrNull(page)?.let { HeroCard(it, "Story ${page + 1} of ${clusters.size}. ") { page - pager.currentPage - pager.currentPageOffsetFraction } }
        }
        Dots(pager)
    }
}

/** [away] is how many pages this one is from the middle. */
@Composable
private fun HeroCard(cluster: Cluster, position: String, away: () -> Float) {
    val model = LocalModel.current
    val place = rememberPlace()
    val story = cluster.lead
    Box(Modifier.fillMaxSize().then(place.modifier).pressable("read") { model.open(story, place.bounds) }.semantics { contentDescription = position + describe(cluster) }.clip(Shapes.Hero)) {
        if (story.image == null) Blank(story, 64.dp, Modifier.fillMaxSize().padding(bottom = 90.dp), Modifier.fillMaxSize())
        else Picture(
            story.image, story.topic,
            Modifier.fillMaxSize().graphicsLayer {
                // The picture lags a little behind its frame, like a view through a window.
                scaleX = 1.14f
                scaleY = 1.14f
                translationX = -away().coerceIn(-1f, 1f) * size.width * 0.07f
            },
            Cut.Large,
        )
        if (cluster.breaking) BreakingTag(Modifier.padding(16.dp))
        Row(
            Modifier.align(Alignment.BottomCenter).padding(10.dp).fillMaxWidth().background(if (Tone.dark) Tone.Raised.copy(alpha = 0.94f) else Color(0xEBFFFFFF), Caption).padding(start = 16.dp, end = 12.dp, top = 13.dp, bottom = 13.dp).clearAndSetSemantics { },
            Arrangement.spacedBy(12.dp), Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (story.topic != Topic.General) Label(story.topic.label, style = Type.Meta, color = Tone.BlueText)
                    Label(from(cluster), Modifier.weight(1f, fill = false), Type.Meta, Tone.BlueText)
                    Ago(story.time)
                }
                Label(story.title, style = Type.Lead, lines = 3)
            }
            Box(Modifier.size(44.dp).background(Tone.Ink, Shapes.Pill), Alignment.Center) { Glyph(ARROW, size = 20.dp) { Tone.Spark } }
        }
    }
}

private val Caption = RoundedCornerShape(23.dp)
private const val ARROW = "M6 12H18M13 7L18 12L13 17"

private fun from(cluster: Cluster) = if (cluster.sources.size > 1) "${cluster.sources.size} outlets" else Catalog.find(cluster.lead.source)?.name.orEmpty()

/** Stands in for a picture: the colour of the topic and the initials of the outlet. */
@Composable
private fun Blank(story: Story, mark: Dp, inner: Modifier, modifier: Modifier) {
    val tint = Tone.of(story.topic)
    Box(
        modifier.drawWithCache {
            val brush = Brush.linearGradient(listOf(lerp(Tone.Well, tint, 0.35f), lerp(Tone.Well, tint, 0.75f)), Offset.Zero, Offset(size.width, size.height))
            onDrawBehind { drawRect(brush) }
        },
    ) { Box(inner, Alignment.Center) { SourceMark(story.source, size = mark) } }
}

@Composable
private fun Dots(pager: PagerState) {
    Canvas(Modifier.fillMaxWidth().height(32.dp)) {
        val unit = 5.dp.toPx()
        val at = pager.currentPage + pager.currentPageOffsetFraction
        fun near(i: Int) = (1 - abs(at - i)).coerceIn(0f, 1f)
        // The widths always add up to the same, so the row stays still while the long one moves along it.
        var x = center.x - (pager.pageCount * unit * 2 - unit + unit * 3.4f) / 2
        for (i in 0 until pager.pageCount) {
            val width = unit + unit * 3.4f * near(i)
            drawRoundRect(lerp(Tone.Ink.copy(alpha = 0.24f), Tone.Ink, near(i)), Offset(x, center.y - unit / 2), Size(width, unit), CornerRadius(unit / 2))
            x += width + unit
        }
    }
}

/** A story on a small pane of glass. All are equally tall, so the two columns stay level. */
@Composable
private fun MiniCard(cluster: Cluster, modifier: Modifier) {
    val model = LocalModel.current
    val place = rememberPlace()
    val story = cluster.lead
    Column(modifier.fillMaxWidth().then(place.modifier).pressable("read") { model.open(story, place.bounds) }.semantics { contentDescription = describe(cluster) }.card().padding(7.dp).clearAndSetSemantics { }) {
        Box(Modifier.fillMaxWidth().height(108.dp).clip(Shapes.Photo)) {
            if (story.image != null) Picture(story.image, story.topic, Modifier.fillMaxSize(), Cut.Medium) else Blank(story, 40.dp, Modifier.fillMaxSize(), Modifier.fillMaxSize())
            if (cluster.breaking) BreakingTag(Modifier.padding(8.dp))
        }
        Column(Modifier.padding(start = 8.dp, end = 6.dp, top = 10.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
            Label(story.title, style = Small, color = if (model.isRead(story)) Tone.Faint else Tone.Ink, lines = 3, least = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Label(from(cluster), Modifier.weight(1f, fill = false), Type.Meta, Tone.BlueText)
                Ago(story.time)
            }
        }
    }
}

private val Small = Type.Head.copy(fontSize = Type.Body.fontSize)

@Composable
private fun MiniBones(modifier: Modifier) {
    Column(modifier.fillMaxWidth().card().padding(7.dp).clearAndSetSemantics { }) {
        Box(Modifier.fillMaxWidth().height(108.dp).background(Tone.Well, Shapes.Photo))
        Column(Modifier.padding(horizontal = 8.dp, vertical = 14.dp), Arrangement.spacedBy(10.dp)) { Bone(0.95f, 13.dp); Bone(0.7f, 13.dp); Bone(0.4f, 10.dp) }
    }
}
