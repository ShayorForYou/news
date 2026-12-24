package com.shayor.meridian.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.meridian.data.*
import com.shayor.meridian.ui.*
import com.shayor.meridian.ui.kit.*
import kotlinx.coroutines.flow.first

private sealed interface Loading {
    data object Busy : Loading
    data class Done(val body: Body) : Loading
    data object Failed : Loading
}

/** One story: its picture and headline at once, then the text, who else covers it, and what to read next. */
@Composable
fun ArticleScreen(story: Story, entry: Entry) {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val edition by model.repository.edition.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    var attempt by remember { mutableStateOf(0) }
    var found by remember { mutableStateOf<Loading>(Loading.Busy) }
    LaunchedEffect(attempt) {
        found = Loading.Busy
        val body = model.repository.body(story)
        // Text put in while the page is still opening would disturb the movement.
        snapshotFlow { entry.settled }.first { it }
        found = if (body == null) Loading.Failed else Loading.Done(body)
        model.read(story)
    }
    DisposableEffect(Unit) { onDispose { if (model.speaker.story == story.id) model.speaker.stop() } }

    val body = (found as? Loading.Done)?.body
    val cluster = remember(edition?.made) { edition?.cluster(story.id) }
    val others = remember(cluster) { cluster?.stories?.filter { it.source != story.source }?.distinctBy { it.source }.orEmpty() }
    // Decided once, so the end of the page doesn't change while it is being read.
    val more = remember(entry.settled) { if (!entry.settled) emptyList() else edition?.clusters?.filter { it.lead.topic == story.topic && it.key != cluster?.key }?.take(5).orEmpty() }
    val image = story.image ?: body?.image
    val base = if (prefs.serif) Serif else Sans
    val text = remember(prefs.serif, prefs.textScale, story.lang) {
        TextStyle(
            fontFamily = base, fontSize = ((if (prefs.serif) 19f else 17f) * prefs.textScale).sp, fontWeight = FontWeight(400), lineHeight = ((if (prefs.serif) 19f else 17f) * prefs.textScale * if (story.lang == Lang.Bangla) 1.75f else 1.56f).sp,
            lineBreak = LineBreak.Paragraph, hyphens = Hyphens.None,
        )
    }
    val speaking = model.speaker.story == story.id
    val part = if (speaking) model.speaker.part else -1
    LaunchedEffect(part) { if (part >= 0) list.animateScrollToItem(part + 1, -260) }

    var letters by remember { mutableStateOf(false) }
    val away = animateFloatAsState(if (readingOn(list) { letters = false } && !letters && !speaking) 1f else 0f, Motion.soft(), label = "away")

    Box(Modifier.fillMaxSize()) {
        SelectionContainer {
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 104.dp)) {
                item("head", "head") { Head(story, image, body, list) }
                when (val state = found) {
                    Loading.Busy -> item("bones") {
                        Column(Modifier.padding(horizontal = 22.dp, vertical = 14.dp), Arrangement.spacedBy(13.dp)) { listOf(1f, 0.95f, 0.98f, 0.6f, 0f, 1f, 0.92f, 0.7f).forEach { if (it == 0f) Spacer(Modifier.height(6.dp)) else Bone(it, 14.dp) } }
                    }
                    Loading.Failed -> item("failed") {
                        Notes("The text couldn’t be loaded", "Check your connection, or read it on the publisher’s site.") { Button("Try again", strong = false) { attempt++ } }
                    }
                    is Loading.Done -> when {
                        state.body.locked -> item("locked") { Notes("This story is for subscribers", "${Catalog.find(story.source)?.name ?: "The publisher"} keeps it behind a subscription. You can read it on their site.") }
                        state.body.blocks.isEmpty() -> item("none") { Notes("Best read on the publisher’s site", "${Catalog.find(story.source)?.name ?: "The publisher"} doesn’t make the full text available to reader apps, or this is a video or live page.") }
                        else -> itemsIndexed(state.body.blocks, { i, _ -> "b$i" }, { _, it -> it.kind }) { i, block -> Paragraph(block, text, i == part, story.topic, first = i == 0) }
                    }
                }
                item("source") {
                    Column(Modifier.padding(horizontal = 22.dp).padding(top = 22.dp, bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
                        Button("Read at ${Catalog.find(story.source)?.name ?: "the source"}", Modifier.fillMaxWidth(), Line.Open) { model.browse(story.url) }
                    }
                }
                if (others.isNotEmpty()) item("others") { Others(others) }
                if (more.isNotEmpty()) {
                    item("more") { Label(if (story.topic == Topic.General) "Keep reading" else "More in ${story.topic.label}", Modifier.padding(start = 22.dp, top = 26.dp, bottom = 12.dp).semantics { heading() }, Type.Section) }
                    items(more, { it.key }, { "row" }) { StoryRow(it, Modifier.padding(horizontal = 14.dp, vertical = 5.dp)) }
                }
            }
        }
        // Keeps the clock and battery readable over any picture.
        Box(Modifier.fillMaxWidth().height(statusBar() + 14.dp).drawBehind { drawRect(Brush.verticalGradient(listOf(Tone.Base[0].copy(alpha = 0.85f), Tone.Base[0].copy(alpha = 0f)))) })
        IconButton(Line.Back, "Back", Modifier.padding(start = 14.dp, top = statusBar() + 8.dp).graphicsLayer { translationY = -away.value * 130.dp.toPx() }.shadow(10.dp, Shapes.Control), Tone.Dock) { model.navigator.back() }
        Bar(story, body, list, speaking, letters, { letters = it }, Modifier.align(Alignment.BottomCenter).graphicsLayer { translationY = away.value * 140.dp.toPx() })
    }
}

@Composable
private fun Head(story: Story, image: String?, body: Body?, list: LazyListState) {
    val model = LocalModel.current
    // On a wide screen the picture leaves room for the headline.
    val window = LocalWindowInfo.current.containerSize
    val shape = if (window.width > window.height) Modifier.height(with(LocalDensity.current) { (window.height * 0.56f).toDp() }) else Modifier.aspectRatio(1.18f)
    Column {
        if (image != null) Box(Modifier.fillMaxWidth().then(shape).clip(androidx.compose.ui.graphics.RectangleShape)) {
            Picture(
                image, story.topic,
                Modifier.fillMaxSize().graphicsLayer {
                    // The picture scrolls at half speed and is covered by the page.
                    val y = if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 0f
                    translationY = y * 0.45f
                },
                cut = Cut.Large,
            )
        } else Spacer(Modifier.height(statusBar() + 66.dp))
        Column(Modifier.padding(horizontal = 22.dp).padding(top = 20.dp, bottom = 8.dp), Arrangement.spacedBy(14.dp)) {
            val place = rememberPlace()
            Row(
                place.modifier.pressable("see all from this source") { model.navigator.open(Page.Outlet(story.source), place.bounds) },
                Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                SourceMark(story.source, size = 34.dp)
                Column(Modifier.weight(1f)) {
                    Label(Catalog.find(story.source)?.name.orEmpty(), style = Type.Label)
                    val length = body?.takeIf { it.blocks.isNotEmpty() }?.let { "  ·  ${it.minutes} min read" }.orEmpty()
                    val since = ago(story.time, Clock.now)
                    Label((if (since == "now") "Just now" else if (since.last() in "mhd") "$since ago" else since) + length, style = Type.Meta, color = Tone.Muted)
                }
                if (story.breaking) BreakingTag()
            }
            Label(story.title, Modifier.semantics { heading() }, Type.Title.copy(fontSize = if (story.title.length > 110) 27.sp else 32.sp, lineHeight = if (story.lang == Lang.Bangla) 44.sp else if (story.title.length > 110) 32.sp else 37.sp), lines = 12)
            // Many feeds send the opening of the text as the summary. Once the text is there, it isn't said twice.
            if (story.summary.isNotEmpty() && body?.opensWith(story.summary) != true) Label(story.summary, style = Type.Large.copy(fontWeight = FontWeight(400), lineHeight = 26.sp), color = Tone.Muted, lines = 12)
            if (story.author != null) Label("By ${story.author}", style = Type.Meta, color = Tone.Faint, lines = 2)
        }
    }
}

@Composable
private fun Paragraph(block: Block, text: TextStyle, spoken: Boolean, topic: Topic, first: Boolean) {
    val lit = animateFloatAsState(if (spoken) 1f else 0f, tween(300), label = "lit")
    val base = Modifier.fillMaxWidth().padding(horizontal = 22.dp).drawBehind {
        if (lit.value > 0f) drawRoundRect(Tone.Gold, Offset(-10.dp.toPx(), 0f), Size(size.width + 20.dp.toPx(), size.height), CornerRadius(12.dp.toPx()), alpha = 0.32f * lit.value)
    }
    when (block.kind) {
        Block.Kind.Text -> Label(block.text, base.padding(vertical = 9.dp), if (first) text.copy(fontWeight = FontWeight(500)) else text, lines = Int.MAX_VALUE)
        Block.Kind.Heading -> Label(block.text, base.padding(top = 22.dp, bottom = 4.dp).semantics { heading() }, Type.Lead, lines = 5)
        Block.Kind.Point -> Row(base.padding(vertical = 5.dp), Arrangement.spacedBy(12.dp)) {
            Box(Modifier.padding(top = 11.dp).size(6.dp).background(Tone.of(topic), Shapes.Pill))
            Label(block.text, style = text, lines = Int.MAX_VALUE)
        }
        Block.Kind.Quote -> Label(block.text, base.padding(vertical = 14.dp, horizontal = 14.dp), Type.Lead.copy(lineHeight = 31.sp), Tone.Muted, lines = Int.MAX_VALUE)
        Block.Kind.Picture -> Column(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), Arrangement.spacedBy(8.dp)) {
            Picture(block.image, topic, Modifier.fillMaxWidth().aspectRatio(1.5f).clip(Shapes.Row), cut = Cut.Large)
            if (block.text.isNotEmpty()) Label(block.text, Modifier.padding(horizontal = 8.dp), Type.Meta, Tone.Muted, lines = 4)
        }
    }
}

@Composable
private fun Notes(title: String, note: String, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp).fillMaxWidth().card().padding(20.dp), Arrangement.spacedBy(6.dp)) {
        Label(title, style = Type.Large, lines = 2)
        Label(note, color = Tone.Muted, lines = 5)
        if (action != null) Box(Modifier.padding(top = 8.dp)) { action() }
    }
}

/** The same event in the words of others, side by side. */
@Composable
private fun Others(stories: List<Story>) {
    val model = LocalModel.current
    Column(Modifier.padding(top = 20.dp)) {
        Label("How others tell it", Modifier.padding(horizontal = 22.dp).semantics { heading() }, Type.Section)
        LazyRow(Modifier.padding(top = 12.dp), contentPadding = PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(stories, { it.id }) { story ->
                val place = rememberPlace()
                Column(place.modifier.pressable("read") { model.open(story, place.bounds) }.width(250.dp).height(172.dp).card(Shapes.Row).padding(16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SourceMark(story.source)
                        Label(Catalog.find(story.source)?.name.orEmpty(), Modifier.weight(1f), Type.Meta)
                        Label(ago(story.time, Clock.now), style = Type.Meta, color = Tone.Faint)
                    }
                    Label(story.title, Modifier.padding(top = 10.dp), Type.Head, lines = 5)
                }
            }
        }
    }
}

/** Whether the reader is moving down the page, when the controls are only in the way. */
@Composable
private fun readingOn(list: LazyListState, onDown: () -> Unit): Boolean {
    var down by remember { mutableStateOf(false) }
    LaunchedEffect(list) {
        var index = 0
        var offset = 0
        snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect { (i, o) ->
            val on = i > index || i == index && o > offset + 6
            if (on || i < index || o < offset - 6) {
                down = on && list.canScrollForward && list.isScrollInProgress
                if (on) onDown()
                index = i
                offset = o
            }
        }
    }
    return down
}

/** Actions within reach of the thumb. They step aside while reading on and come back on scrolling up. */
@Composable
private fun Bar(story: Story, body: Body?, list: LazyListState, speaking: Boolean, letters: Boolean, onLetters: (Boolean) -> Unit, modifier: Modifier) {
    val model = LocalModel.current
    val prefs by model.prefs.collectAsStateWithLifecycle()
    val progress = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(list, body) {
        val count = body?.blocks?.size ?: return@LaunchedEffect
        if (count == 0) return@LaunchedEffect
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.let { it.index.toFloat() } ?: 0f }.collect { progress.floatValue = (it / (count + 1)).coerceIn(0f, 1f) }
    }
    val line = animateFloatAsState(progress.floatValue, tween(420, easing = Motion.Out), label = "progress")

    Column(modifier.navigationBarsPadding().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(
            letters, enter = scaleIn(Motion.lively(), 0.86f, TransformOrigin(0.5f, 1f)) + fadeIn(tween(140)), exit = scaleOut(tween(150), 0.92f, TransformOrigin(0.5f, 1f)) + fadeOut(tween(130)),
        ) {
            Column(Modifier.padding(16.dp).floating(Shapes.Card).padding(14.dp).width(272.dp), Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(Line.Minus, "Smaller text", color = Tone.Well) { model.change { it.copy(textScale = (it.textScale - 0.1f).coerceAtLeast(0.8f)) } }
                    Label("${(prefs.textScale * 100).toInt()}%", Modifier.weight(1f), Type.Large, align = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(Line.Plus, "Larger text", color = Tone.Well) { model.change { it.copy(textScale = (it.textScale + 0.1f).coerceAtMost(1.6f)) } }
                }
                Segments(listOf("Serif", "Sans"), if (prefs.serif) 0 else 1, Modifier.fillMaxWidth()) { choice -> model.change { it.copy(serif = choice == 0) } }
            }
        }
        Row(
            Modifier.floating(Shapes.Bar).drawBehind {
                // How far the reader has come, along the upper edge.
                val edge = 22.dp.toPx()
                val y = 1.dp.toPx()
                if (line.value > 0f) drawLine(Tone.GoldLine, Offset(edge, y), Offset(edge + (size.width - 2 * edge) * line.value, y), 2.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
            }.padding(6.dp),
        ) {
            BarButton(Line.Letters, "Text size and font", letters) { onLetters(!letters) }
            val parts = remember(story, body) { body?.blocks.orEmpty().mapIndexedNotNull { i, b -> if (b.kind == Block.Kind.Picture) null else i to b.text } }
            BarButton(if (speaking) Line.Stop else Line.Listen, if (speaking) "Stop reading aloud" else "Read aloud", speaking, parts.isNotEmpty()) { if (speaking) model.speaker.stop() else model.speaker.start(story.id, story.lang, parts) }
            SaveButton(story, Modifier.size(56.dp, 52.dp)) { Tone.Muted }
            BarButton(Line.Share, "Share") { model.share(story) }
            BarButton(Line.Open, "Open on the web") { model.browse(story.url) }
        }
    }
}

@Composable
private fun BarButton(icon: String, description: String, active: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val on = animateFloatAsState(if (active) 1f else 0f, tween(200), label = "on")
    Box(
        Modifier.pressable(enabled = enabled, onClick = onClick).semantics { contentDescription = description }.size(56.dp, 52.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .drawBehind { if (on.value > 0f) drawRoundRect(Tone.Hair, cornerRadius = CornerRadius(16.dp.toPx()), alpha = on.value) },
        Alignment.Center,
    ) { Glyph(icon, size = 23.dp) { androidx.compose.ui.graphics.lerp(Tone.Muted, Tone.Ink, on.value) } }
}
