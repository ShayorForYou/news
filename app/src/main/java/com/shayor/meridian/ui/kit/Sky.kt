package com.shayor.meridian.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp

/** The time, updated twice a minute. Labels such as "5m" read it, and nothing else has to know. */
object Clock {
    var now by mutableLongStateOf(System.currentTimeMillis())
}

/** What moves the light behind the app: the colour of the topic being read. */
@Stable
class Sky {
    /** Read while drawing, so a swipe between topics recolours the sky without composing anything. */
    var tint by mutableStateOf<(() -> Color)?>(null)
}

/**
 * Paints the room behind the app: three soft lights on a pale ground, blue from the left, gold from the right and white
 * between them. The backdrop uses it, and so does the strip that lists fade into below the clock.
 */
@Stable
class SkyPainter internal constructor(private val sky: Sky, private val tinted: State<Float>) {
    /** [full] is the size of the whole backdrop, of which the canvas may only be the top. */
    fun DrawScope.paint(full: Size) {
        drawRect(Brush.verticalGradient(Tone.Base, startY = 0f, endY = full.height), size = full)
        fun at(x: Float, y: Float) = Offset(x * full.width, y * full.height)
        val reach = full.maxDimension
        val tint = if (Tone.dark) null else sky.tint?.invoke() // the night stays neutral
        val blue = if (tint == null) Tone.GlowBlue else lerp(Tone.GlowBlue, tint.copy(alpha = 0.62f), tinted.value)
        glow(at(0.05f, 0.3f), reach * 0.52f, blue)
        glow(at(0.55f, 0.78f), reach * 0.38f, Tone.GlowWhite)
        glow(at(1.06f, 0.6f), reach * 0.36f, Tone.GlowGold)
    }
}

@Composable
fun rememberSkyPainter(sky: Sky): SkyPainter {
    val tinted = animateFloatAsState(if (sky.tint != null) 1f else 0f, spring(dampingRatio = 1f, stiffness = 120f), label = "tinted")
    return remember(sky) { SkyPainter(sky, tinted) }
}

/**
 * The light behind the app. It is still unless something moves it, and moving it only draws. While still it is kept as a
 * texture, so the gradients aren't worked out again for every frame of a scroll.
 */
@Composable
fun Backdrop(painter: SkyPainter, modifier: Modifier = Modifier) = Canvas(modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) { with(painter) { paint(size) } }

/**
 * A strip of the same sky over the top of a list, fading out downwards. Masking only this strip is far cheaper than masking
 * the list. [shift] is how far the strip has been moved down with its page, so that it still matches the sky behind it.
 */
@Composable
fun SkyFade(painter: SkyPainter, height: Dp, modifier: Modifier = Modifier, shift: () -> Float = { 0f }) {
    val window = LocalWindowInfo.current
    Canvas(modifier.fillMaxWidth().height(height).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; clip = true }) {
        translate(top = -shift()) { with(painter) { paint(Size(size.width, window.containerSize.height.toFloat())) } }
        drawRect(Brush.verticalGradient(0.62f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
    }
}

private fun DrawScope.glow(center: Offset, radius: Float, color: Color) =
    drawCircle(Brush.radialGradient(0f to color, 0.45f to color.copy(alpha = color.alpha * 0.5f), 1f to color.copy(alpha = 0f), center = center, radius = radius), radius, center)
