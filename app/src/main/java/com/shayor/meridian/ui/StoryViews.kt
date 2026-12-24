package com.shayor.meridian.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.shayor.meridian.data.*
import com.shayor.meridian.ui.kit.*
import java.text.DateFormat
import java.util.Date

/** Where an element is, looked up only when it is tapped, so scrolling does no extra work. */
class Place {
    private var at: LayoutCoordinates? = null
    /** The full bounds, also of parts that are scrolled out of view. */
    val bounds: Rect? get() = at?.takeIf { it.isAttached }?.let { Rect(it.positionInRoot(), it.size.toSize()) }
    val visible: Rect? get() = at?.takeIf { it.isAttached }?.boundsInRoot()
    val modifier: Modifier = Modifier.onPlaced { at = it }
}

@Composable
fun rememberPlace() = remember { Place() }

fun ago(time: Long, now: Long): String {
    val minutes = (now - time) / MINUTE
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "${minutes}m"
        minutes < 24 * 60 -> "${minutes / 60}h"
        minutes < 7 * 24 * 60 -> "${minutes / (24 * 60)}d"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(time))
    }
}

/** Said in full for screen readers. */
private fun spokenAgo(time: Long, now: Long): String = ago(time, now).let {
    when (it.last()) {
        'm' -> it.dropLast(1) + " minutes ago"
        'h' -> it.dropLast(1) + " hours ago"
        'd' -> it.dropLast(1) + " days ago"
        else -> it
    }
}

/** The sizes pictures are decoded at. There are only a few, so screens can share what is in memory. The last is for covers of videos, which are upright. */
enum class Cut(internal val tail: String, internal val width: Int, internal val height: Int) { Small("s", 300, 300), Medium("m", 560, 380), Cover("c", 420, 680), Large("l", 1080, 860), Tall("t", 1080, 1920) }

/** Whether the reader saves mobile data. Provided once, so that not every picture has to watch the settings. */
val LocalSaver = compositionLocalOf { false }

/** A picture from the web. If a smaller cut of it is in memory, that shows at once and the sharp one is laid over it. */
@Composable
fun Picture(url: String?, topic: Topic, modifier: Modifier = Modifier, cut: Cut = Cut.Small) {
    val tint = Tone.of(topic)
    val base = modifier.drawBehind { drawRect(lerp(Tone.Well, tint, 0.22f)) }
    if (url == null) {
        Box(base)
        return
    }
    AsyncImage(rememberPicture(url, cut), null, base, contentScale = ContentScale.Crop)
}

@Composable
fun rememberPicture(url: String?, cut: Cut): ImageRequest {
    val model = LocalModel.current
    val saver = LocalSaver.current
    val context = LocalContext.current
    return remember(url, cut, saver) {
        val memory = SingletonImageLoader.get(context).memoryCache
        val ready = Cut.entries.filter { it < cut }.map { "$url#${it.tail}" }.lastOrNull { memory?.get(MemoryCache.Key(it)) != null }
        ImageRequest.Builder(context).data(url).memoryCacheKey("$url#${cut.tail}").placeholderMemoryCacheKey(ready).size(cut.width, cut.height)
            .networkCachePolicy(if (model.mayLoadPictures(saver)) CachePolicy.ENABLED else CachePolicy.DISABLED).crossfade(220).build()
    }
}

/** Marks a picture that is the cover of a video. */
@Composable
fun PlayBadge(modifier: Modifier = Modifier) =
    Box(modifier.size(30.dp).background(Color(0x99141416), Shapes.Pill), Alignment.Center) { Glyph(Line.Play, Modifier.padding(start = 1.dp), 15.dp, 2.2f) { Color.White } }

/** Outlets are told apart by initials in their own colour. */
@Composable
fun SourceMark(id: String, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    val source = Catalog.find(id)
    val color = Color(source?.color ?: 0xFF6E7F9C)
    val mark = source?.mark ?: "?"
    Box(modifier.size(size).background(color, RoundedCornerShape(size * 0.32f)).clearAndSetSemantics { }, Alignment.Center) {
        val scale = when (mark.length) { 1 -> 0.56f; 2 -> 0.43f; else -> 0.33f }
        Label(mark, style = Type.Tiny.copy(fontSize = (size.value * scale).sp, letterSpacing = 0.sp), color = Color.White)
    }
}

/** Watches the clock, but is composed again only when its own words change. */
@Composable
fun Ago(time: Long, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    val text by remember(time) { derivedStateOf { ago(time, Clock.now) } }
    Label(text, modifier, Type.Meta, if (color == Color.Unspecified) Tone.Muted else color)
}

@Composable
fun Meta(story: Story, sources: List<String>, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val shown = (listOf(story.source) + sources.filter { it != story.source }).take(3)
        shown.forEachIndexed { i, id -> SourceMark(id, Modifier.padding(start = if (i > 0) 3.dp else 0.dp)) }
        Label(if (sources.size > 1) "${sources.size} outlets" else Catalog.find(story.source)?.name.orEmpty(), Modifier.weight(1f, fill = false).padding(start = 8.dp), Type.Meta, if (color == Color.Unspecified) Tone.BlueText else color)
        Ago(story.time, Modifier.padding(start = 8.dp), color)
    }
}

@Composable
fun BreakingTag(modifier: Modifier = Modifier, text: String = "Breaking") {
    Box(modifier.background(Tone.Flare, Shapes.Tag).padding(horizontal = 9.dp, vertical = 4.dp)) { Label(text, style = Type.Tiny, color = Tone.OnFlare) }
}

@Composable
fun SaveButton(story: Story, modifier: Modifier = Modifier, color: () -> Color = { Tone.Muted }) {
    val model = LocalModel.current
    val haptic = LocalHapticFeedback.current
    val saved = model.isSaved(story)
    Box(
        modifier.size(44.dp).pressable(role = Role.Checkbox) {
            haptic.performHapticFeedback(if (saved) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
            model.toggleSaved(story)
        }.semantics { contentDescription = "Save for later"; toggleableState = ToggleableState(saved) },
        Alignment.Center,
    ) { SaveGlyph(saved, size = 20.dp, color = color) }
}

private fun describe(story: Story, sources: Int, now: Long) = buildString {
    if (story.breaking) append("Breaking. ")
    append(story.title).append(". ").append(Catalog.find(story.source)?.name.orEmpty())
    if (sources > 1) append(" and ${sources - 1} more")
    append(", ").append(spokenAgo(story.time, now))
}

fun describe(story: Story) = describe(story, 1, Clock.now)
fun describe(cluster: Cluster) = describe(cluster.lead, cluster.sources.size, Clock.now)

/** The usual row: headline and outlet, with a small picture. */
@Composable
fun StoryRow(cluster: Cluster, modifier: Modifier = Modifier) = StoryRow(cluster.lead, cluster.sources, modifier)

@Composable
fun StoryRow(story: Story, sources: List<String> = listOf(story.source), modifier: Modifier = Modifier) {
    val model = LocalModel.current
    val place = rememberPlace()
    val read = model.isRead(story)
    Row(
        modifier.fillMaxWidth().then(place.modifier).pressable("read") { model.open(story, place.bounds) }.semantics { contentDescription = describe(story, sources.size, Clock.now) }.card(Shapes.Row).padding(start = 16.dp, end = 12.dp, top = 12.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f).heightIn(min = if (story.image != null) 102.dp else 60.dp)) {
            if (story.breaking) BreakingTag(Modifier.padding(top = 2.dp, bottom = 6.dp))
            Label(story.title, Modifier.padding(end = 6.dp).clearAndSetSemantics { }, Type.Head, if (read) Tone.Faint else Tone.Ink, lines = 3)
            Row(Modifier.height(46.dp), verticalAlignment = Alignment.CenterVertically) {
                Meta(story, sources, Modifier.weight(1f))
                SaveButton(story)
            }
        }
        if (story.image != null) Box(Modifier.padding(bottom = 12.dp), Alignment.Center) {
            Picture(story.image, story.topic, Modifier.size(90.dp).clip(Shapes.Thumb))
            if (story.video != null) PlayBadge()
        }
    }
}

/** A story with a wide picture, to give a list its rhythm. */
@Composable
fun LeadCard(cluster: Cluster, modifier: Modifier = Modifier) {
    val model = LocalModel.current
    val place = rememberPlace()
    val story = cluster.lead
    Column(modifier.fillMaxWidth().then(place.modifier).pressable("read") { model.open(story, place.bounds) }.semantics { contentDescription = describe(cluster) }.card()) {
        Box(Modifier.padding(8.dp)) {
            Picture(story.image, story.topic, Modifier.fillMaxWidth().aspectRatio(16 / 9.5f).clip(Shapes.Photo), cut = Cut.Large)
            if (story.breaking) BreakingTag(Modifier.padding(12.dp))
            if (story.video != null) PlayBadge(Modifier.align(Alignment.TopEnd).padding(12.dp))
        }
        Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)) {
            Label(story.title, Modifier.padding(end = 8.dp).clearAndSetSemantics { }, Type.Lead, if (model.isRead(story)) Tone.Faint else Tone.Ink, lines = 3)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Meta(story, cluster.sources, Modifier.weight(1f))
                SaveButton(story)
            }
        }
    }
}

/** The shape of a row while the first stories load. */
@Composable
fun RowBones(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().card(Shapes.Row).padding(16.dp).clearAndSetSemantics { }, Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
            Bone(0.96f); Bone(0.8f)
            Spacer(Modifier.height(10.dp))
            Bone(0.4f, 11.dp)
        }
        Box(Modifier.size(80.dp).drawBehind { drawRoundRect(Tone.Well, size = Size(size.width, size.height), cornerRadius = CornerRadius(14.dp.toPx())) })
    }
}
