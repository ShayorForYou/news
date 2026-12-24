package com.shayor.meridian.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shayor.meridian.Update
import com.shayor.meridian.data.Note
import com.shayor.meridian.data.Release
import com.shayor.meridian.ui.LocalModel
import com.shayor.meridian.ui.kit.*
import java.util.Locale
import kotlinx.coroutines.delay

/** Notes shown before the reader asks for the rest. */
private const val FEW = 3

/**
 * The app and its version as one row like any other, with everything about updates in it: the globe turns while it looks, the line
 * under the name tells how things stand, and the button at the end does whatever comes next. Only a new version adds its notes below.
 */
@Composable
fun VersionRow(modifier: Modifier = Modifier) {
    val updater = LocalModel.current.updater
    val state by updater.state.collectAsStateWithLifecycle()
    val release = state.release()
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(release != null) {
        if (release != null) {
            delay(380) // the notes have unfolded by then
            view.bringIntoView()
        }
    }
    Column(modifier.fillMaxWidth().bringIntoViewRequester(view)) {
        Row(Modifier.heightIn(min = 66.dp).padding(start = 16.dp, end = 16.dp, top = 9.dp, bottom = 9.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Mark(state is Update.Checking, size = 40.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Label("Meridian", style = Type.Label.copy(fontSize = Type.Body.fontSize))
                val part by updater.progress.collectAsStateWithLifecycle()
                val problem = (state as? Update.Ready)?.problem
                Label(
                    when (val now = state) {
                        Update.Unknown -> "Version ${updater.version}"
                        Update.Checking -> "Looking for a newer version"
                        Update.Latest -> "Version ${updater.version}, up to date"
                        is Update.Unreachable -> now.why
                        is Update.Ready -> problem ?: "Version ${now.release.version} is available"
                        is Update.Loading -> if (now.release.size > 0) "${size((part * now.release.size).toLong())} of ${size(now.release.size)}" else "Downloading"
                        is Update.Installing -> "Waiting for you to confirm"
                    },
                    // Not while it counts, which would be read out all the time.
                    if (state is Update.Loading) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    Type.Meta.copy(fontWeight = Type.Body.fontWeight, lineHeight = Type.Body.lineHeight), if (problem != null) Tone.Flare else Tone.Muted, lines = 4,
                )
                if (state is Update.Loading) Bar(part)
            }
            when (val now = state) {
                is Update.Ready -> Go(if (now.problem == null) "Update" else "Try again") { updater.install(now.release) }
                is Update.Loading -> Chip("Cancel", onClick = updater::cancel)
                is Update.Installing -> Chip("Ask again") { updater.install(now.release) } // its question can be dismissed without an answer
                Update.Checking -> Unit
                else -> Chip("Check", label = "check for updates", onClick = updater::check)
            }
        }
        AnimatedVisibility(
            release != null && release.notes.isNotEmpty(), enter = expandVertically(tween(320, easing = Motion.Out)) + fadeIn(tween(260, 90)), exit = shrinkVertically(tween(260)) + fadeOut(tween(110)),
        ) { if (release != null) Notes(release) }
    }
}

private fun Update.release(): Release? = when (this) {
    is Update.Ready -> release
    is Update.Loading -> release
    is Update.Installing -> release
    else -> null
}

/** The one button in the settings that asks to be pressed, in the colour of chosen things. */
@Composable
private fun Go(text: String, onClick: () -> Unit) = Box(Modifier.pressable(onClick = onClick).heightIn(min = 48.dp), Alignment.Center) {
    Box(Modifier.heightIn(min = 38.dp).drawBehind { pill(Offset.Zero, size, 1f) }.padding(horizontal = 18.dp), Alignment.Center) {
        Label(text, style = Type.Label.copy(fontWeight = Type.Head.fontWeight), color = Tone.OnPicked)
    }
}

@Composable
private fun Bar(part: Float) {
    val shown = animateFloatAsState(part, tween(260), label = "part")
    Canvas(Modifier.padding(top = 5.dp).fillMaxWidth().height(4.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(part, 0f..1f) }) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(Tone.Resting, cornerRadius = round)
        if (shown.value > 0f) drawRoundRect(Tone.Switched, size = Size((size.width * shown.value).coerceAtLeast(size.height), size.height), cornerRadius = round)
    }
}

/** What is new, in line with the text of the row above. */
@Composable
private fun Notes(release: Release) {
    var all by remember(release) { mutableStateOf(release.notes.size <= FEW + 1) }
    Column(Modifier.fillMaxWidth().animateContentSize(tween(320, easing = Motion.Out)).padding(start = 70.dp, end = 18.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp)) {
        (if (all) release.notes else release.notes.take(FEW)).forEach { NoteLine(it) }
        if (!all) Box(Modifier.pressable { all = true }.heightIn(min = 44.dp), Alignment.CenterStart) { Label("Show all changes", style = Type.Meta) }
    }
}

@Composable
private fun NoteLine(note: Note) {
    val line = Type.Meta.copy(fontWeight = Type.Body.fontWeight, lineHeight = Type.Body.lineHeight)
    when (note.kind) {
        Note.Kind.Heading -> Label(note.text, Modifier.padding(top = 4.dp).semantics { heading() }, Type.Meta.copy(fontWeight = Type.Head.fontWeight), lines = 3)
        Note.Kind.Text -> Label(note.text, style = line, color = Tone.Muted, lines = 20)
        Note.Kind.Point -> Label(
            note.text,
            Modifier.drawBehind { drawCircle(Tone.GoldLine, 2.dp.toPx(), Offset(3.dp.toPx(), line.fontSize.toPx() * line.lineHeight.value / 2)) }.padding(start = 14.dp),
            line, Tone.Muted, lines = 20,
        )
    }
}

private fun size(bytes: Long) = String.format(Locale.US, "%.1f MB", bytes / 1_000_000f)
