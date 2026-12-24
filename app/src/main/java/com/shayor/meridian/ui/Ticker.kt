package com.shayor.meridian.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.dp
import com.shayor.meridian.data.Cluster
import com.shayor.meridian.ui.kit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.coroutines.coroutineContext
import kotlin.math.exp

/** Where the endless strip stands. [width] is the length of its headlines, after which they begin again. */
@Stable
class Reel(private val speed: Float) {
    var at by mutableFloatStateOf(0f)
        private set
    var width = 0f
    var held = false
    /** From 0, standing, to 1, at full speed. It changes gently, so the strip never starts or stops with a jerk. */
    private var pace = 0f
    /** What is left of a flick, in pixels per second. */
    private var push = 0f

    fun step(seconds: Float) {
        pace += ((if (held) 0f else 1f) - pace) * (1 - exp(-7f * seconds))
        push = if (held) 0f else push * exp(-3.2f * seconds)
        move((speed * pace + push) * seconds)
    }

    fun move(by: Float) {
        if (width > 0f && by != 0f) at = (at + by).mod(width)
    }

    fun flick(velocity: Float) {
        push = velocity
    }

    fun stop() {
        pace = 0f
        push = 0f
    }

    fun rewind() {
        stop()
        at = 0f
    }
}

val TickerHeight = 44.dp
private val Night = Color(0xFF0B0B0D)
private val Words = Type.Label.copy(fontSize = Type.Body.fontSize, textMotion = TextMotion.Animated) // glyphs may stand between two pixels, so slow movement doesn't shiver

/**
 * The black band of headlines. The strip is laid out once and drawn twice in a row; from then on only its layer moves, so a
 * frame costs next to nothing. It rests under a finger, can be pushed along, and doesn't run at all unless [running].
 */
@Composable
fun Ticker(newest: List<Cluster>, urgent: Set<Long>, modifier: Modifier = Modifier, running: () -> Boolean) {
    val density = LocalDensity.current
    val reel = remember(density) { Reel(with(density) { 44.dp.toPx() }) }
    val active by rememberUpdatedState(running)
    var shown by remember { mutableStateOf(emptyList<Cluster>()) }
    val light = remember { Animatable(0f) }
    LaunchedEffect(newest) {
        if (newest.map { it.key } != shown.map { it.key }) {
            if (shown.isNotEmpty()) {
                delay(1200) // news comes in bursts
                while (reel.held) delay(200) // not under the finger of someone reading
                light.animateTo(0f, tween(200))
            }
            shown = newest
            reel.rewind()
        }
        light.animateTo(1f, tween(420)) // also when an earlier change was interrupted halfway
    }
    LaunchedEffect(reel) {
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect // animations are switched off on this phone
        snapshotFlow { active() }.collectLatest { on ->
            reel.stop()
            if (!on) return@collectLatest
            var last = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                reel.step(((now - last) / 1e9f).coerceIn(0f, 0.05f))
                last = now
            }
        }
    }
    val place = rememberPlace()
    Row(
        modifier.fillMaxWidth().height(TickerHeight).then(place.modifier).drawBehind {
            drawRect(Night)
            if (Tone.dark) {
                drawLine(Tone.Hair, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
                drawLine(Tone.Hair, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label("Latest", Modifier.padding(start = 20.dp, end = 6.dp), Type.Label.copy(fontWeight = Type.Head.fontWeight), Color(0xFFCFC3AB))
        Box(
            Modifier.weight(1f).fillMaxHeight().clipToBounds()
                .drawWithCache {
                    val reach = 22.dp.toPx()
                    val left = Brush.horizontalGradient(listOf(Night, Night.copy(alpha = 0f)), 0f, reach)
                    val right = Brush.horizontalGradient(listOf(Night.copy(alpha = 0f), Night), size.width - reach, size.width)
                    onDrawWithContent {
                        drawContent()
                        // Shades laid over the ends cost far less than fading the text itself.
                        val part = Size(reach, size.height - 2.dp.toPx())
                        drawRect(left, Offset(0f, 1.dp.toPx()), part)
                        drawRect(right, Offset(size.width - reach, 1.dp.toPx()), part)
                    }
                }
                .pointerInput(reel) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        reel.held = true
                        try {
                            do { val event = awaitPointerEvent(PointerEventPass.Final) } while (event.changes.any { it.pressed })
                        } finally {
                            reel.held = false
                        }
                    }
                }
                .draggable(rememberDraggableState { reel.move(-it) }, Orientation.Horizontal, onDragStopped = { reel.held = false; reel.flick(-it) }),
            Alignment.CenterStart,
        ) {
            Row(
                Modifier.wrapContentWidth(Alignment.Start, unbounded = true).graphicsLayer {
                    translationX = -reel.at
                    alpha = light.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
            ) {
                if (shown.isNotEmpty()) {
                    Strip(shown, urgent, Modifier.onSizeChanged { reel.width = it.width.toFloat() }) { place }
                    Strip(shown, urgent, Modifier.clearAndSetSemantics { }) { place }
                }
            }
        }
    }
}

@Composable
private fun Strip(clusters: List<Cluster>, urgent: Set<Long>, modifier: Modifier, place: () -> Place) {
    val model = LocalModel.current
    Row(modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
        // A few headlines alone wouldn't fill the band.
        repeat((LEAST + clusters.size - 1) / clusters.size) { round ->
            for (cluster in clusters) {
                val breaking = cluster.key in urgent
                Row(
                    Modifier.fillMaxHeight().pressable("read") { model.open(cluster.lead, place().bounds) }
                        .then(if (round == 0) Modifier.semantics(mergeDescendants = true) { if (breaking) contentDescription = "Breaking" } else Modifier.clearAndSetSemantics { }).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (breaking) Label("Breaking", Modifier.padding(end = 8.dp).clearAndSetSemantics { }, Words.copy(fontWeight = Type.Head.fontWeight), Color(0xFFF08672))
                    Label(cluster.lead.title, style = Words, color = Color.White)
                }
                Spacer(Modifier.size(14.dp, 1.dp).drawBehind { drawRect(Color(0xFF8A8F98)) })
            }
        }
    }
}

private const val LEAST = 8
