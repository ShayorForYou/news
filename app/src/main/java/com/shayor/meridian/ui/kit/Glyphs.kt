package com.shayor.meridian.ui.kit

import kotlin.math.abs
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Line icons on a 24 grid. */
object Line {
    const val Today = "M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8M12 3.500v1.200M12 19.300v1.200M3.500 12h1.200M19.300 12h1.200M6 6l.85.85M17.150 17.150l.85.85M18 6l-.85.85M6.850 17.150l-.85.85"
    const val Topics = "M5 6.500H19M5 12H15M5 17.500H11"
    const val Live = "M12 10.500a1.500 1.500 0 1 0 0 3a1.500 1.500 0 1 0 0-3M8 8a5.700 5.700 0 0 0 0 8M16 8a5.700 5.700 0 0 1 0 8M5.200 5.200a9.600 9.600 0 0 0 0 13.600M18.800 5.200a9.600 9.600 0 0 1 0 13.600"
    const val Save = "M8 4.500h8a1.500 1.500 0 0 1 1.500 1.500V19.500L12 15.500L6.500 19.500V6a1.500 1.500 0 0 1 1.500-1.500"
    const val Search = "M10.800 5a5.800 5.800 0 1 0 0 11.600a5.800 5.800 0 1 0 0-11.600M15 15L19.500 19.500"
    const val Settings = "M4.500 8H12.500M17.500 8H19.500M15 5.500a2.500 2.500 0 1 0 0 5a2.500 2.500 0 1 0 0-5M4.500 16H6.500M11.500 16H19.500M9 13.500a2.500 2.500 0 1 0 0 5a2.500 2.500 0 1 0 0-5"
    const val Back = "M14.500 5.500L8 12L14.500 18.500"
    const val Next = "M9.500 5.500L16 12L9.500 18.500"
    const val Play = "M9 6.500L18 12L9 17.500V6.500"
    const val Sound = "M4.500 9.500V14.500H7.500L12 18.500V5.500L7.500 9.500H4.500M15 9.300a4 4 0 0 1 0 5.400M17.400 6.800a7.500 7.500 0 0 1 0 10.400"
    const val Silent = "M4.500 9.500V14.500H7.500L12 18.500V5.500L7.500 9.500H4.500M15.500 9.700L20 14.300M20 9.700L15.500 14.300"
    const val Close = "M6.500 6.500L17.500 17.500M17.500 6.500L6.500 17.500"
    const val Share = "M12 14.500V4M8 7.500L12 3.700L16 7.500M7.500 11H6.500a1.500 1.500 0 0 0-1.500 1.500V18.500a1.500 1.500 0 0 0 1.500 1.500H17.500a1.500 1.500 0 0 0 1.500-1.500V12.500a1.500 1.500 0 0 0-1.500-1.500H16.500"
    const val Listen = "M4.500 13.500V13a7.500 7.500 0 0 1 15 0v.5M6 13h1.500v5.500H6a1.500 1.500 0 0 1-1.500-1.500v-2.500a1.500 1.500 0 0 1 1.500-1.500M18 13h-1.500v5.500H18a1.500 1.500 0 0 0 1.500-1.500v-2.500a1.500 1.500 0 0 0-1.500-1.500"
    const val Stop = "M8.500 7h7a1.500 1.500 0 0 1 1.500 1.500v7a1.500 1.500 0 0 1-1.500 1.500h-7a1.500 1.500 0 0 1-1.500-1.500v-7a1.500 1.500 0 0 1 1.500-1.500"
    const val Letters = "M3.500 18L8.500 6L13.500 18M5.200 14H11.800M20.500 12.500V18M20.500 15.250a2.750 2.750 0 1 0-5.500 0a2.750 2.750 0 1 0 5.500 0"
    const val Open = "M13.500 4.500H19.500V10.500M19.500 4.500L11.500 12.500M17.500 14V18a1.500 1.500 0 0 1-1.500 1.500H6a1.500 1.500 0 0 1-1.500-1.500V8A1.500 1.500 0 0 1 6 6.500H10"
    const val Plus = "M12 5.500V18.500M5.500 12H18.500"
    const val Moon = "M19 14.200A7.600 7.600 0 1 1 9.800 5a6 6 0 0 0 9.200 9.200"
    const val Book = "M12 7C10 5.500 7 5.200 4.500 5.500V17.500C7 17.200 10 17.500 12 19C14 17.500 17 17.200 19.500 17.500V5.500C17 5.200 14 5.500 12 7V19"
    const val Globe = "M12 4.500a7.500 7.500 0 1 0 0 15a7.500 7.500 0 1 0 0-15M4.500 12H19.500M12 4.500c-4.300 4.500-4.300 10.500 0 15M12 4.500c4.300 4.500 4.300 10.500 0 15"
    const val Lock = "M7.500 11H16.500a1.500 1.500 0 0 1 1.500 1.500V18a1.500 1.500 0 0 1-1.500 1.500H7.500a1.500 1.500 0 0 1-1.500-1.500V12.500a1.500 1.500 0 0 1 1.500-1.500M8.500 11V8.500a3.500 3.500 0 0 1 7 0V11"
    const val Info = "M12 4.500a7.500 7.500 0 1 0 0 15a7.500 7.500 0 1 0 0-15M12 11.300V15.500M12 8.300V8.400"
    const val Words = "M9.500 5L7.500 19M16.500 5L14.500 19M5 9.500H19.500M4.500 14.500H19"
    const val Mute = "M12 4.500a7.500 7.500 0 1 0 0 15a7.500 7.500 0 1 0 0-15M6.700 6.700L17.300 17.300"
    const val Flash = "M13 4L6 13.500H11.500L11 20L18 10.500H12.500L13 4"
    const val Data = "M8.500 5V18.500M5 15L8.500 18.500L12 15M15.500 19V5.500M12 9L15.500 5.500L19 9"
    const val Paper = "M5 5.500H16V17a2 2 0 0 0 2 2H7a2 2 0 0 1-2-2V5.500M16 9.500H19V17a1.500 1.500 0 0 1-1.500 2M8 9H13M8 12.500H13"
    const val Minus = "M5.500 12H18.500"
    const val Check = "M5.500 12.500L10 17L18.500 7.500"
    const val Bell = "M6.500 16.500V11a5.500 5.500 0 0 1 11 0v5.500M4.500 16.500H19.500M10 19.500H14"
    const val Clock = "M12 4.500a7.500 7.500 0 1 0 0 15a7.500 7.500 0 1 0 0-15M12 8V12L14.500 14"
    const val Cloud = "M5 5L19 19M8.500 8.200A5 5 0 0 0 7.500 18H16M10.800 7.200a5 5 0 0 1 6.300 3.900a3.500 3.500 0 0 1 2.200 5.200"
}

private val parsed = HashMap<String, Path>()

/** Only used while composing, which happens on one thread. */
private fun pathOf(data: String): Path = parsed.getOrPut(data) { PathParser().parsePathString(data).toPath() }

@Composable
fun Glyph(data: String, modifier: Modifier = Modifier, size: Dp = 22.dp, weight: Float = 1.7f, color: () -> Color = { Tone.Ink }) {
    val path = remember(data) { pathOf(data) }
    val stroke = remember(weight) { Stroke(weight, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    Canvas(modifier.size(size)) { scale(this.size.minDimension / 24f, Offset.Zero) { drawPath(path, color(), style = stroke) } }
}

/** A bookmark that fills from the bottom when it is set. */
@Composable
fun SaveGlyph(saved: Boolean, modifier: Modifier = Modifier, size: Dp = 22.dp, color: () -> Color = { Tone.Ink }) {
    val path = remember { pathOf(Line.Save) }
    val stroke = remember { Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    val fill = animateFloatAsState(if (saved) 1f else 0f, Motion.lively(), label = "fill")
    Canvas(modifier.size(size)) {
        scale(this.size.minDimension / 24f, Offset.Zero) {
            val t = fill.value
            val pop = 1f + 0.18f * sin(t.coerceIn(0f, 1f) * PI.toFloat())
            scale(pop, Offset(12f, 12f)) {
                if (t > 0f) drawContext.canvas.run {
                    save()
                    clipRect(0f, 20f - 16f * t, 24f, 24f)
                    drawPath(path, Tone.Gold)
                    restore()
                }
                drawPath(path, color(), style = stroke)
            }
        }
    }
}

/**
 * The mark: the earth, tilted as it is, white by day and a gold rim by night, with a meridian between them. While [busy] it turns; it
 * always finishes the day it is on, so it never jumps.
 */
@Composable
fun Mark(busy: Boolean, modifier: Modifier = Modifier, size: Dp = 34.dp) {
    val round = remember { Animatable(0f) }
    LaunchedEffect(busy) {
        if (!busy && round.value == 0f) return@LaunchedEffect
        do {
            round.animateTo(1f, tween(((1 - round.value) * 2200).toInt().coerceAtLeast(1), easing = LinearEasing))
            round.snapTo(0f)
        } while (busy)
    }
    val shape = remember(size) { Squircle(size * 0.31f) }
    Spacer(modifier.size(size).tile(shape, size * 0.12f).background(Tone.Ink, shape).drawWithCache {
        val side = this.size.minDimension
        val day = Path()
        val r = side * 0.27f
        val middle = Offset(side / 2, side / 2)
        val rim = Stroke(side * 0.044f)
        onDrawBehind {
            rotate(23.4f, middle) {
                drawCircle(Tone.Gold, r - rim.width / 2, middle, style = rim)
                daylight(day, middle, r, REST + round.value * 2 * PI.toFloat())
                drawPath(day, Tone.OnInk)
            }
        }
    })
}

/** Where the line stands when the mark is still: a little past noon. */
private const val REST = 4.355f

/** The lit part of a globe after turning by [angle]: half its outline, closed by the curve of a meridian. */
private fun daylight(path: Path, middle: Offset, r: Float, angle: Float) {
    val turn = angle % (2 * PI.toFloat())
    val right = turn < PI.toFloat()
    val x = r * cos(if (right) turn else turn - PI.toFloat())
    val bulge = abs(x).coerceAtLeast(0.01f)
    path.rewind()
    path.arcTo(Rect(middle, r), 270f, if (right) 180f else -180f, true)
    path.arcTo(Rect(middle.x - bulge, middle.y - r, middle.x + bulge, middle.y + r), 90f, if (x > 0) -180f else 180f, false)
    path.close()
}
