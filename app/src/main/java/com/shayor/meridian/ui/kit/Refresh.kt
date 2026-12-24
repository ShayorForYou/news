package com.shayor.meridian.ui.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How a refresh went, in a few words. */
data class Refreshed(val text: String, val ok: Boolean = true)

/**
 * The whole course of one pull, from the finger to the page sliding back. A single coroutine runs it from start to end, so
 * the page always returns, however long loading takes and whatever comes of it.
 */
@Stable
private class Puller(private val limit: Float, private val rest: Float, private val scope: CoroutineScope, private val haptic: HapticFeedback, private val load: suspend () -> Refreshed) : NestedScrollConnection {
    var pull by mutableFloatStateOf(0f)
        private set
    private val settle = Animatable(0f)
    var loading by mutableStateOf(false)
        private set
    /** Set while the outcome is shown. */
    var outcome by mutableStateOf<Refreshed?>(null)
        private set
    private var armed = false
    private var running = false

    val shift get() = maxOf(pull, settle.value)
    /** How far the ring is drawn. */
    val drawn get() = if (loading || outcome != null) 1f else (shift / limit).coerceIn(0f, 1f)
    val shown get() = (shift / rest).coerceIn(0f, 1f)

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (pull <= 0f || available.y >= 0 || source != NestedScrollSource.UserInput) return Offset.Zero
        val used = available.y.coerceAtLeast(-pull)
        pull += used
        arm()
        return Offset(0f, used)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y <= 0 || source != NestedScrollSource.UserInput || running) return Offset.Zero
        pull += available.y * 0.5f / (1 + pull / limit)
        arm()
        return Offset(0f, available.y)
    }

    private fun arm() {
        if (pull >= limit == armed) return
        armed = !armed
        if (armed) haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (pull <= 0f) return Velocity.Zero
        val from = pull
        val go = armed
        armed = false
        if (go) running = true
        scope.launch {
            settle.snapTo(from)
            pull = 0f
            if (go) refresh() else settle.animateTo(0f, Motion.settle())
        }
        return available
    }

    private suspend fun refresh() {
        try {
            loading = true
            scope.launch { settle.animateTo(rest, Motion.soft()) }
            val began = System.nanoTime()
            val result = load()
            delay(900 - (System.nanoTime() - began) / 1_000_000) // a flicker would look like a fault
            outcome = result
            loading = false
            haptic.performHapticFeedback(if (result.ok) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
            delay(1300)
            settle.animateTo(0f, Motion.settle())
        } finally {
            loading = false
            outcome = null
            running = false
        }
    }
}

/**
 * Pulling the page down brings a small pill out from behind it. A ring closes with the pull, turns while loading, and ends
 * as a tick beside a word on what was found. The page is only moved on its layer, never laid out again, so it follows the
 * finger exactly. The pill lies above the page, so nothing on it can cover the pill. [content] is told how far it has been
 * moved, in pixels, to be read while drawing.
 */
@Composable
fun PullToRefresh(onRefresh: suspend () -> Refreshed, top: Dp, modifier: Modifier = Modifier, content: @Composable BoxScope.(shift: () -> Float) -> Unit) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val load by rememberUpdatedState(onRefresh)
    val puller = remember(density) { with(density) { Puller(84.dp.toPx(), 66.dp.toPx(), scope, haptic) { load() } } }
    val shift = remember(puller) { { puller.shift } }
    Box(modifier.nestedScroll(puller)) {
        RefreshPill(
            puller,
            Modifier.zIndex(1f).align(Alignment.TopCenter).graphicsLayer {
                val t = puller.shown
                alpha = (t * 2.5f - 0.6f).coerceIn(0f, 1f)
                scaleX = lerp(0.6f, 1f, t)
                scaleY = scaleX
                translationY = top.toPx() + (puller.shift - size.height) / 2
            },
        )
        Box(Modifier.graphicsLayer { translationY = puller.shift }) { content(shift) }
    }
}

@Composable
private fun RefreshPill(puller: Puller, modifier: Modifier) {
    // Kept while the pill leaves, so it doesn't change on its way out.
    val outcome = puller.outcome
    Row(
        modifier.height(44.dp).tile(Shapes.Pill, 8.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            if (puller.loading) contentDescription = "Refreshing"
        }.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Ring(puller)
        AnimatedVisibility(outcome != null, enter = expandHorizontally(Motion.soft(), Alignment.Start) + fadeIn(tween(220, 90))) {
            Label(outcome?.text.orEmpty(), Modifier.padding(start = 9.dp, end = 7.dp), Type.Label)
        }
    }
}

@Composable
private fun Ring(puller: Puller) {
    val time = remember { mutableFloatStateOf(0f) } // seconds spent loading
    val finish = remember { Animatable(0f) }
    LaunchedEffect(puller.loading) {
        if (!puller.loading) return@LaunchedEffect
        finish.snapTo(0f)
        time.floatValue = 0f
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time.floatValue = (it - start) / 1e9f }
    }
    val outcome = puller.outcome
    LaunchedEffect(outcome) { if (outcome != null) finish.animateTo(1f, tween(620, easing = Motion.Out)) else { finish.snapTo(0f); time.floatValue = 0f } }
    Spacer(
        Modifier.size(24.dp).drawWithCache {
            val u = 1.dp.toPx()
            val line = Stroke(2.4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val mark = Stroke(2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val r = 9 * u
            val middle = Offset(size.width / 2, size.height / 2)
            val corner = middle - Offset(r, r)
            val box = Size(2 * r, 2 * r)
            val path = Path()
            onDrawBehind {
                val end = finish.value
                val t = time.floatValue
                // The arc grows and shrinks as it turns. At the first moment it is just what the pull has drawn.
                val sweep = lerp(puller.drawn * (170f + 100f * cos(t * 3.4f)), 360f, end)
                val from = -90f + t * 330f
                drawCircle(Tone.Hair, r, middle, style = line)
                drawArc(Tone.Ink, from, sweep, false, corner, box, style = line)
                if (end < 1f && sweep > 8f) {
                    // A bead of gold at the head of the arc.
                    val head = (from + sweep) * PI.toFloat() / 180f
                    drawCircle(Tone.GoldLine, 2.5f * u * (1 - end), middle + Offset(cos(head), sin(head)) * r)
                }
                if (end > 0f) {
                    val good = outcome?.ok != false
                    drawCircle(if (good) Tone.Ink else Tone.Flare, (r + 1.2f * u) * end, middle)
                    val part = ((end - 0.4f) / 0.6f).coerceIn(0f, 1f)
                    if (part > 0f) if (good) {
                        tick(path, middle, part, u)
                        drawPath(path, Tone.Spark, style = mark)
                    } else {
                        drawLine(Tone.OnFlare, middle - Offset(0f, 4.5f * u), middle + Offset(0f, (-4.5f + 5.5f * part) * u), mark.width, StrokeCap.Round)
                        drawCircle(Tone.OnFlare, 1.2f * u * part, middle + Offset(0f, 4.5f * u))
                    }
                }
            }
        },
    )
}
