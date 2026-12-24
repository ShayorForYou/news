package com.shayor.meridian.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.dp

@Stable
class Horizon {
    internal var change by mutableStateOf<(() -> Unit)?>(null)

    /** Runs [apply], which switches the theme, and lets the new light roll down over the old one. */
    fun cross(apply: () -> Unit) {
        if (change == null) change = apply
    }
}

/**
 * Night falls from the top of the screen like a horizon passing over it, with a soft edge. A picture of the old theme lies
 * on top and is wiped away, so the screen below is already the real one.
 */
@Composable
fun HorizonHost(horizon: Horizon, content: @Composable () -> Unit) {
    val layer = rememberGraphicsLayer()
    val fall = remember { Animatable(0f) }
    var recording by remember { mutableStateOf(false) }
    var before by remember { mutableStateOf<ImageBitmap?>(null) }
    val paint = remember { Paint() }

    LaunchedEffect(horizon.change) {
        val apply = horizon.change ?: return@LaunchedEffect
        try {
            recording = true
            repeat(2) { withFrameNanos { } } // one frame to notice, one to fill the layer
            val picture = layer.toImageBitmap()
            fall.snapTo(0f)
            before = picture
            recording = false
            apply()
            withFrameNanos { } // everything takes its new colours in this frame; the wipe starts after it
            fall.animateTo(1f, tween(820, easing = Motion.InOut))
        } finally {
            recording = false
            before = null
            horizon.change = null
        }
    }
    Box(
        Modifier.fillMaxSize().drawWithContent {
            if (recording) {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
            } else drawContent()
            before?.let { picture ->
                val edge = 220.dp.toPx()
                val line = -edge + (size.height + edge) * fall.value
                drawContext.canvas.saveLayer(Rect(Offset.Zero, size), paint)
                drawImage(picture)
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), line, line + edge), Offset.Zero, Size(size.width, size.height), blendMode = BlendMode.DstIn)
                drawContext.canvas.restore()
                drawRect(
                    Brush.verticalGradient(listOf(Color.Transparent, Tone.Gold.copy(alpha = 0.34f * (1 - fall.value)), Color.Transparent), line, line + edge),
                    Offset(0f, line), Size(size.width, edge),
                )
            }
        },
    ) { content() }
}
