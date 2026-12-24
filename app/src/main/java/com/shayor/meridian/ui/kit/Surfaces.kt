package com.shayor.meridian.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Frosted glass: a sheen that thins towards the lower right, and a rim that catches the light. The sky shows through it.
 * There is no blur, which would have to be worked out again for every frame of a scroll.
 */
fun Modifier.panel(shape: Shape = Shapes.Panel): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val end = Offset(size.width, size.height)
    fun slant(light: List<Float>) = Brush.linearGradient(
        0f to Color.White.copy(alpha = light[0]), 0.5f to Color.White.copy(alpha = light[1]), 1f to Color.White.copy(alpha = light[2]), start = Offset.Zero, end = end,
    )
    val fill = slant(Tone.Glass)
    val rim = slant(Tone.Rim)
    val line = Stroke(1.dp.toPx())
    onDrawBehind {
        drawOutline(outline, fill)
        drawOutline(outline, rim, style = line)
    }
}

/** The same glass for the many cards of a list: one even tint and rim instead of gradients, which costs the graphics chip less. */
fun Modifier.card(shape: Shape = Shapes.Card): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val fill = Color.White.copy(alpha = if (Tone.dark) 0.065f else 0.56f)
    val rim = Color.White.copy(alpha = if (Tone.dark) 0.09f else 0.8f)
    val line = Stroke(1.dp.toPx())
    onDrawBehind {
        drawOutline(outline, fill)
        drawOutline(outline, rim, style = line)
    }
}

/** A solid piece that lies on the glass. */
@Composable
fun Modifier.tile(shape: Shape, lift: Dp = 5.dp): Modifier =
    shadow(lift, shape, ambientColor = Tone.Shade.copy(alpha = 0.35f), spotColor = Tone.Shade.copy(alpha = 0.35f)).background(Tone.Raised, shape)

/** The surface of the bars that float over the page. */
@Composable
fun Modifier.floating(shape: Shape): Modifier =
    shadow(16.dp, shape, ambientColor = Tone.Shade.copy(alpha = 0.4f), spotColor = Tone.Shade.copy(alpha = 0.4f)).background(Tone.Dock, shape).border(1.dp, if (Tone.dark) Tone.Hair else Color.White, shape)

/** A glass panel with its name in a pill across the middle of its upper edge. */
@Composable
fun TitledPanel(title: String, modifier: Modifier = Modifier, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier) {
        Column(Modifier.padding(top = 16.dp).fillMaxWidth().panel().padding(top = 26.dp, bottom = 8.dp), content = content)
        Row(
            Modifier.align(Alignment.TopCenter).heightIn(min = 32.dp).tile(Shapes.Pill).padding(horizontal = 17.dp).semantics(mergeDescendants = true) { heading() },
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Label(title, style = Type.Meta, color = if (note == null) Tone.Ink else Tone.Muted)
            if (note != null) Label(note, style = Type.Meta)
        }
    }
}

/** An icon on a small tile, at the start of a row. */
@Composable
fun IconTile(icon: String, modifier: Modifier = Modifier) = Box(modifier.size(40.dp).tile(Shapes.Tile, 3.dp), Alignment.Center) { Glyph(icon, size = 19.dp) }

/** A row of a panel: what it is, what it does, and its control beside or [below] it. */
@Composable
fun PanelRow(
    icon: String, title: String, note: String? = null, modifier: Modifier = Modifier, divider: Boolean = true, below: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().drawBehind { if (divider) drawLine(Tone.Hair, Offset(70.dp.toPx(), 0f), Offset(size.width - 18.dp.toPx(), 0f), 1.dp.toPx()) }) {
        Row(Modifier.heightIn(min = 66.dp).padding(start = 16.dp, end = 16.dp, top = 11.dp, bottom = 11.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            IconTile(icon)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Label(title, style = Type.Label.copy(fontSize = Type.Body.fontSize), lines = 2)
                if (note != null) Label(note, style = Type.Meta.copy(fontWeight = Type.Body.fontWeight, lineHeight = Type.Body.lineHeight), color = Tone.Muted, lines = 6)
            }
            if (trailing != null) trailing()
        }
        if (below != null) Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 16.dp)) { below() }
    }
}
