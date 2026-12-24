package com.shayor.meridian.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.util.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pressing sinks an element a little. It is a single draw node, made only once a finger or the keyboard touches it, so rows
 * in a long list pay nothing for it.
 */
private object Sink : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = SinkNode(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 1
}

private class SinkNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private val depth = Animatable(0f)
    private var focused = false

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { event ->
                when (event) {
                    is PressInteraction.Press -> coroutineScope.launch { depth.animateTo(1f, tween(110)) }
                    is PressInteraction.Release, is PressInteraction.Cancel -> coroutineScope.launch { depth.animateTo(0f, Motion.lively()) }
                    is FocusInteraction.Focus -> { focused = true; invalidateDraw() }
                    is FocusInteraction.Unfocus -> { focused = false; invalidateDraw() }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        // The same few pixels for a small button and a wide card.
        val by = 1f - depth.value * (7.dp.toPx() / size.maxDimension).coerceAtMost(0.1f)
        if (by == 1f) drawContent() else scale(by) { this@draw.drawContent() }
        if (focused) drawRoundRect(Tone.Ink, cornerRadius = CornerRadius(20.dp.toPx().coerceAtMost(size.minDimension / 2)), style = Stroke(2.dp.toPx()))
    }
}

fun Modifier.pressable(label: String? = null, role: Role = Role.Button, enabled: Boolean = true, onClick: () -> Unit): Modifier =
    clickable(interactionSource = null, indication = Sink, enabled = enabled, onClickLabel = label, role = role, onClick = onClick)

/** For something as large as the screen, which must not sink when it is touched. */
fun Modifier.pressableFlat(label: String, onClick: () -> Unit): Modifier = clickable(interactionSource = null, indication = null, onClickLabel = label, onClick = onClick)

@Composable
fun IconButton(icon: String, description: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, onClick: () -> Unit) {
    val surface = if (color == Color.Unspecified) Modifier.card(Shapes.Control) else Modifier.background(color, Shapes.Control).border(1.dp, Tone.Hair, Shapes.Control)
    Box(modifier.size(46.dp).pressable(onClick = onClick).semantics { contentDescription = description }.then(surface), Alignment.Center) { Glyph(icon, size = 20.dp) }
}

@Composable
fun Button(text: String, modifier: Modifier = Modifier, icon: String? = null, strong: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    val ink = if (strong) Tone.OnInk else Tone.Ink
    val surface = if (strong) Modifier.background(Tone.Ink, Shapes.Pill) else Modifier.card(Shapes.Pill)
    Row(
        modifier.pressable(enabled = enabled, onClick = onClick).graphicsLayer { alpha = if (enabled) 1f else 0.4f }.heightIn(min = 52.dp).then(surface).padding(horizontal = 24.dp, vertical = 10.dp),
        Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (icon != null) Glyph(icon, size = 18.dp) { if (strong) Tone.Spark else ink }
        Label(text, style = Type.Label.copy(fontSize = Type.Body.fontSize), color = ink)
    }
}

/** Every chip is drawn this tall, inside a taller area that can be touched. Rows of chips therefore need no gap between them. */
private val CHIP = 38.dp
private val TOUCH = 48.dp

/** A short action or a word. For things that can be on or off there is [Choice]. */
@Composable
fun Chip(text: String, modifier: Modifier = Modifier, icon: String? = null, label: String? = null, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(modifier.pressable(label) { haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); onClick() }.heightIn(min = TOUCH), Alignment.Center) {
        Row(
            Modifier.heightIn(min = CHIP).tile(Shapes.Pill, 3.dp).padding(start = 16.dp, end = if (icon == null) 16.dp else 7.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Label(text, Modifier.weight(1f, fill = false), Type.Label)
            if (icon != null) Box(Modifier.size(24.dp).background(Tone.Hair, Shapes.Pill), Alignment.Center) { Glyph(icon, size = 12.dp, weight = 2.4f) { Tone.Muted } }
        }
    }
}

/** The pill of whatever is chosen, [t] of the way there from an outline. The same for chips, tabs and rows of choices. */
internal fun DrawScope.pill(at: Offset, size: Size, t: Float) {
    val line = lerp(1f, 1.3f, t).dp.toPx()
    val round = CornerRadius(size.height / 2)
    if (t > 0f) drawRoundRect(Tone.Picked, at, size, round, alpha = t)
    drawRoundRect(lerp(Tone.Ghost, Tone.PickedRim, t), at + Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius((size.height - line) / 2), Stroke(line))
}

/**
 * Something to switch on or off among others. Off, it is an outline with its word in the middle. Switched on, the pill fills,
 * the word steps aside and a small tick is drawn beside it. One number drives all of it while drawing, so nothing is composed or
 * laid out on the way, and it can turn round at any moment.
 */
@Composable
fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, role: Role = Role.Checkbox, onClick: () -> Unit) {
    val on = animateFloatAsState(if (selected) 1f else 0f, spring(0.9f, 420f, 0.002f), label = "on")
    val haptic = LocalHapticFeedback.current
    Box(
        modifier.pressable(role = role) { haptic.performHapticFeedback(if (selected) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn); onClick() }
            .semantics { if (role == Role.Checkbox) toggleableState = ToggleableState(selected) else this.selected = selected }.heightIn(min = TOUCH),
        Alignment.Center,
    ) {
        Box(
            Modifier.heightIn(min = CHIP).drawWithCache {
                val mark = Path()
                val u = 1.dp.toPx()
                val stroke = Stroke(1.7f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
                onDrawBehind {
                    val t = on.value.coerceIn(0f, 1f)
                    pill(Offset.Zero, size, t)
                    val drawn = ((t - 0.3f) / 0.7f).coerceIn(0f, 1f)
                    if (drawn > 0f) {
                        tick(mark, Offset(19 * u, size.height / 2), drawn, u * 0.9f)
                        drawPath(mark, Tone.PickedMark, style = stroke)
                    }
                }
            }.padding(horizontal = 22.dp),
            Alignment.Center,
        ) { TintedLabel(text, Modifier.graphicsLayer { translationX = 8.dp.toPx() * on.value }, Type.Label) { lerp(Tone.Muted, Tone.OnPicked, on.value.coerceIn(0f, 1f)) } }
    }
}

/** Fills [path] with the first [part] of a tick around [center], in units of [u]. */
internal fun tick(path: Path, center: Offset, part: Float, u: Float) {
    val first = (part / 0.35f).coerceAtMost(1f)
    val second = ((part - 0.35f) / 0.65f).coerceAtLeast(0f)
    path.rewind()
    path.moveTo(center.x - 4.8f * u, center.y + 0.3f * u)
    path.lineTo(center.x + (-4.8f + 3.3f * first) * u, center.y + (0.3f + 3.3f * first) * u)
    if (second > 0f) path.lineTo(center.x + (-1.5f + 6.3f * second) * u, center.y + (3.6f - 7f * second) * u)
}

/** Lets a group of things rise into place one after the other, the first time they are seen. */
@Composable
fun rememberArrival(): (Int) -> Modifier {
    val at = remember { Animatable(0f) }
    LaunchedEffect(Unit) { at.animateTo(1f, tween(1000, 120, LinearEasing)) }
    return remember {
        { i ->
            Modifier.graphicsLayer {
                val t = Motion.Out.transform(((at.value - i * 0.045f) / 0.5f).coerceIn(0f, 1f))
                alpha = t
                translationY = (1 - t) * 22.dp.toPx()
            }
        }
    }
}

/** The knob runs ahead and its tail follows, so it stretches on its way; the track warms up behind it. */
@Composable
fun Toggle(on: Boolean, modifier: Modifier = Modifier) {
    val at = animateFloatAsState(if (on) 1f else 0f, spring(0.82f, 560f), label = "at")
    val stretch = animateFloatAsState(if (on) 1f else 0f, spring(1f, 300f), label = "stretch")
    Canvas(modifier.size(52.dp, 31.dp)) {
        val t = at.value.coerceIn(0f, 1f)
        drawRoundRect(lerp(Tone.Resting, Tone.Switched, t), cornerRadius = CornerRadius(size.height / 2))
        val gap = 3.dp.toPx()
        val knob = size.height - 2 * gap
        val run = size.width - 2 * gap - knob
        val from = minOf(at.value, stretch.value).coerceAtLeast(0f)
        val to = maxOf(at.value, stretch.value).coerceAtMost(1f)
        val start = Offset(gap + from * run, gap)
        val shape = Size((to - from) * run + knob, knob)
        drawRoundRect(Color.Black.copy(alpha = 0.14f), start + Offset(0f, 1.dp.toPx()), shape, CornerRadius(knob / 2)) // a hint of shade under the knob
        drawRoundRect(lerp(if (Tone.dark) Color(0xFFC9C9CF) else Color.White, Tone.Knob, t), start, shape, CornerRadius(knob / 2))
    }
}

/** One of a few. The thumb stretches in the direction it travels. */
@Composable
fun Segments(options: List<String>, selected: Int, modifier: Modifier = Modifier, role: Role = Role.Tab, onSelect: (Int) -> Unit) {
    val lead = animateFloatAsState(selected.toFloat(), spring(0.8f, 560f), label = "lead")
    val trail = animateFloatAsState(selected.toFloat(), spring(0.92f, 230f), label = "trail")
    val haptic = LocalHapticFeedback.current
    Row(
        modifier.height(48.dp).background(Tone.Groove, Shapes.Pill).padding(4.dp).drawBehind {
            val cell = size.width / options.size
            val from = minOf(lead.value, trail.value)
            val to = maxOf(lead.value, trail.value) + 1
            val thumb = Size((to - from) * cell, size.height)
            pill(Offset(from * cell, 0f), thumb, 1f)
        },
    ) {
        options.forEachIndexed { i, option ->
            Box(
                Modifier.weight(1f).fillMaxHeight().pressable(role = role) { if (i != selected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick); onSelect(i) }.semantics { this.selected = i == selected },
                Alignment.Center,
            ) { Label(option, style = if (i == selected) Type.Label.copy(fontWeight = Type.Head.fontWeight) else Type.Label, color = if (i == selected) Tone.OnPicked else Tone.Muted, align = TextAlign.Center) }
        }
    }
}

@Composable
fun Field(
    state: TextFieldState, hint: String, modifier: Modifier = Modifier, icon: String = Line.Search, autoFocus: Boolean = false, web: Boolean = false, onDone: () -> Unit = {},
) {
    val requester = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    if (autoFocus) LaunchedEffect(Unit) {
        delay(380) // the page finishes opening before the keyboard comes in
        requester.requestFocus()
    }
    Row(modifier.height(50.dp).background(Tone.Raised.copy(alpha = if (Tone.dark) 0.6f else 0.8f), Shapes.Pill).border(1.dp, Tone.Hair, Shapes.Pill).padding(start = 16.dp, end = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(icon, size = 20.dp) { Tone.Muted }
        Box(Modifier.weight(1f).padding(horizontal = 12.dp), Alignment.CenterStart) {
            if (state.text.isEmpty()) Label(hint, color = Tone.Faint)
            BasicTextField(
                state, Modifier.fillMaxWidth().focusRequester(requester).semantics { contentDescription = hint }, lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = Type.Body.copy(color = Tone.Ink), cursorBrush = SolidColor(Tone.Ink),
                keyboardOptions = KeyboardOptions(imeAction = if (web) ImeAction.Go else ImeAction.Search, autoCorrectEnabled = false, keyboardType = if (web) KeyboardType.Uri else KeyboardType.Text),
                onKeyboardAction = { focus.clearFocus(); onDone() },
            )
        }
        if (state.text.isNotEmpty()) Box(Modifier.size(44.dp).pressable { state.clearText() }.semantics { contentDescription = "Clear" }, Alignment.Center) { Glyph(Line.Close, size = 17.dp) { Tone.Muted } }
    }
}

/** A dot that keeps sending out a ring while [active]. */
@Composable
fun Pulse(active: Boolean, modifier: Modifier = Modifier, color: () -> Color) {
    if (!active) {
        Canvas(modifier.size(18.dp)) { drawCircle(color(), 4.dp.toPx()) }
        return
    }
    val wave = rememberInfiniteTransition(label = "pulse").animateFloat(0f, 1f, infiniteRepeatable(tween(1700, easing = LinearEasing), RepeatMode.Restart), label = "wave")
    Canvas(modifier.size(18.dp)) {
        val t = Motion.Out.transform(wave.value)
        drawCircle(color(), (4 + 5 * t).dp.toPx(), alpha = (1 - t) * 0.6f)
        drawCircle(color(), 4.dp.toPx())
    }
}

@Composable
fun Empty(icon: String, title: String, note: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 56.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Glyph(icon, Modifier.padding(bottom = 8.dp), 32.dp, 1.4f) { Tone.Faint }
        Label(title, style = Type.Lead, align = TextAlign.Center, lines = 2)
        Label(note, Modifier.widthIn(max = 320.dp), color = Tone.Muted, align = TextAlign.Center, lines = 5)
        if (action != null) Box(Modifier.padding(top = 12.dp)) { action() }
    }
}

/** A bar in the place of text that is still loading. */
@Composable
fun Bone(width: Float, height: Dp = 15.dp, modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth(width).height(height).background(Tone.Well, Shapes.Pill))
