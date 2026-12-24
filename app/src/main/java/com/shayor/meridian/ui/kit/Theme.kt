package com.shayor.meridian.ui.kit

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.shayor.meridian.R
import com.shayor.meridian.data.Topic

/** Every colour in the app by its role. [glass], [rim] and [base] are gradients, the first two from top left to bottom right. */
private class Palette(
    val ground: Color, val card: Color, val raised: Color, val dock: Color, val well: Color,
    val ink: Color, val onInk: Color, val muted: Color, val faint: Color, val hair: Color,
    val gold: Color, val goldLine: Color, val blue: Color, val blueText: Color, val flare: Color, val onFlare: Color,
    val chip: Color, val track: Color, val shade: Color, val picked: Color, val pickedRim: Color, val onPicked: Color, val pickedMark: Color, val ghost: Color, val switched: Color, val resting: Color, val knob: Color, val groove: Color,
    val glass: List<Float>, val rim: List<Float>, val base: List<Color>, val glowBlue: Color, val glowGold: Color, val glowWhite: Color,
)

private val Day = Palette(
    ground = Color(0xFFE6E8EB), card = Color.White, raised = Color.White, dock = Color.White, well = Color(0xFFDDE2E8),
    ink = Color(0xFF0B0B0D), onInk = Color.White, muted = Color(0xFF50565F), faint = Color(0xFF676E78), hair = Color(0x140B0B0D),
    gold = Color(0xFFD9C49C), goldLine = Color(0xFFB09A70), blue = Color(0xFF5B8BCB), blueText = Color(0xFF335D95), flare = Color(0xFFC4402F), onFlare = Color.White,
    chip = Color(0x8CFFFFFF), track = Color(0x8CFFFFFF), shade = Color(0xFF3B4A5E), picked = Color(0xFFE9E1D2), pickedRim = Color(0xFFB5A789), onPicked = Color(0xFF2C261B), pickedMark = Color(0xFF6E6147), ghost = Color(0x2E0B0B0D), switched = Color(0xFFBCAD8D), resting = Color(0x240B0B0D), knob = Color.White, groove = Color(0x99FFFFFF),
    glass = listOf(0.58f, 0.44f, 0.32f), rim = listOf(0.95f, 0.4f, 0.75f),
    base = listOf(Color(0xFFD5DEE8), Color(0xFFE6E8EB), Color(0xFFDFDDD5)),
    glowBlue = Color(0xFF9DBFE6), glowGold = Color(0x80DCCDA8), glowWhite = Color(0xE6FFFFFF),
)

/** Neutral near-black, so that pictures bring the only colour. No tint in the greys and barely any light behind the glass. */
private val Night = Palette(
    ground = Color(0xFF0B0B0D), card = Color(0xFF17171A), raised = Color(0xFF28282C), dock = Color(0xFF1B1B1E), well = Color(0xFF222225),
    ink = Color(0xFFF3F3F5), onInk = Color(0xFF0B0B0D), muted = Color(0xFFB0B0B6), faint = Color(0xFF8E8E95), hair = Color(0x1AFFFFFF),
    gold = Color(0xFFCFC3AB), goldLine = Color(0xFFBFB297), blue = Color(0xFF9C9CA4), blueText = Color(0xFFD2D2D7), flare = Color(0xFFF47C69), onFlare = Color(0xFF0B0B0D),
    chip = Color(0x0DFFFFFF), track = Color(0x1AFFFFFF), shade = Color.Black, picked = Color(0xFF3B3832), pickedRim = Color(0xFF8E8673), onPicked = Color(0xFFF1EDE4), pickedMark = Color(0xFFCFC3AB), ghost = Color(0x2EFFFFFF), switched = Color(0xFFA69D89), resting = Color(0xFF3A3A3F), knob = Color(0xFF1B1B1E), groove = Color(0x73000000),
    glass = listOf(0.085f, 0.065f, 0.05f), rim = listOf(0.16f, 0.06f, 0.1f),
    base = listOf(Color(0xFF17171A), Color(0xFF0E0E10), Color(0xFF0B0B0D)),
    glowBlue = Color(0x0FFFFFFF), glowGold = Color(0x0AFFFFFF), glowWhite = Color(0x08FFFFFF),
)

/** Reading a colour while drawing is enough to follow a change of theme. */
object Tone {
    var dark by mutableStateOf(false)
    private val now get() = if (dark) Night else Day

    val Ground get() = now.ground
    val Card get() = now.card
    /** Solid pieces that lie on the glass. */
    val Raised get() = now.raised
    val Dock get() = now.dock
    val Well get() = now.well
    /** Text, icons, and whatever is selected or most important. */
    val Ink get() = now.ink
    val OnInk get() = now.onInk
    val Muted get() = now.muted
    val Faint get() = now.faint
    val Hair get() = now.hair
    /** The one accent, used in small amounts: a muted gold, never bright. */
    val Gold get() = now.gold
    /** Gold for thin lines, which need to be a little deeper. */
    val GoldLine get() = now.goldLine
    /** A small mark on top of [Ink]. Gold would be lost on the pale ink of the night. */
    val Spark get() = if (dark) now.onInk else now.gold
    val Blue get() = now.blue
    val BlueText get() = now.blueText
    /** Kept for breaking news alone, so that it always means something. */
    val Flare get() = now.flare
    val OnFlare get() = now.onFlare
    /** Whatever is chosen among others: a soft sand fill, its fine edge, the text on it and its tick. */
    val Picked get() = now.picked
    val PickedRim get() = now.pickedRim
    val OnPicked get() = now.onPicked
    val PickedMark get() = now.pickedMark
    /** The outline of a chip that is not chosen. */
    val Ghost get() = now.ghost
    /** The track of a switch that is on, and of one that is off, and the knob on the first. */
    val Switched get() = now.switched
    val Resting get() = now.resting
    val Knob get() = now.knob
    /** What the thumb of a row of choices slides in, far enough from [Picked] to set it off. */
    val Groove get() = now.groove
    /** A chip that is not chosen. */
    val Chip get() = now.chip
    /** A groove cut into glass, for things that slide. */
    val Track get() = now.track
    internal val Shade get() = now.shade
    internal val Glass get() = now.glass
    internal val Rim get() = now.rim
    internal val Base get() = now.base
    internal val GlowBlue get() = now.glowBlue
    internal val GlowGold get() = now.glowGold
    internal val GlowWhite get() = now.glowWhite

    fun of(topic: Topic) = when (topic) {
        Topic.World -> Color(0xFF3E74EE)
        Topic.Bangladesh -> Color(0xFF0FA377)
        Topic.Business -> Color(0xFF6F8F45)
        Topic.Tech -> Color(0xFF8657F2)
        Topic.Science -> Color(0xFF12A2C0)
        Topic.Health -> Color(0xFFEA5A8B)
        Topic.Culture -> Color(0xFFBE50D3)
        Topic.Sport -> Color(0xFFEE672D)
        Topic.General -> Color(0xFF6E7F9C)
    }
}

private fun outfit(weight: Int) = Font(R.font.outfit, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))

/** Newsreader is cut for each size; this is the sturdy drawing meant for running text. */
private fun newsreader(weight: Int) =
    Font(R.font.newsreader, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.Setting("opsz", 16f)))

/** The voice of the app, headlines included. */
val Sans = FontFamily(outfit(400), outfit(500), outfit(600))
/** For the text of articles, if the reader likes. */
val Serif = FontFamily(newsreader(400), newsreader(500), newsreader(600))

private fun type(size: Float, weight: Int, line: Float, tracking: Float = 0f, breaks: LineBreak = LineBreak.Simple) = TextStyle(
    fontFamily = Sans, fontSize = size.sp, fontWeight = FontWeight(weight), letterSpacing = tracking.em, lineHeight = line.em, lineBreak = breaks,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

object Type {
    val Title = type(32f, 500, 1.14f, -0.03f, LineBreak.Heading)
    val Hero = type(25f, 500, 1.18f, -0.025f, LineBreak.Heading)
    val Lead = type(20f, 500, 1.24f, -0.018f, LineBreak.Heading)
    val Head = type(16.5f, 500, 1.3f, -0.01f)
    val Section = type(22f, 500, 1.2f, -0.025f)
    val Large = type(17f, 500, 1.35f, -0.01f)
    val Body = type(15f, 400, 1.45f)
    val Label = type(14f, 400, 1.3f)
    val Meta = type(12.5f, 400, 1.3f)
    val Tiny = type(11f, 500, 1.2f, 0.01f)
}

object Motion {
    /** Fast start, long soft landing. For everything that enters. */
    val Out = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    val InOut = CubicBezierEasing(0.65f, 0f, 0.35f, 1f)
    fun <T> settle() = spring<T>(dampingRatio = 1f, stiffness = 340f)
    fun <T> soft() = spring<T>(dampingRatio = 0.88f, stiffness = 260f)
    fun <T> lively() = spring<T>(dampingRatio = 0.62f, stiffness = 460f)
}

/** Rounded rectangle whose curvature eases in, like the panels in modern device hardware. */
class Squircle(private val radius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val half = size.minDimension / 2
        val r = with(density) { radius.toPx() }.coerceAtMost(half)
        if (r <= 0f) return Outline.Rectangle(Rect(Offset.Zero, size))
        val e = (r * 1.5f).coerceAtMost(half).coerceAtLeast(r) // where the straight edge ends
        // Control distance chosen so the curve passes through the same diagonal point as a circular corner.
        val c = e * ((8f * 0.29289f * r / e - 1f) / 3f)
        val w = size.width
        val h = size.height
        return Outline.Generic(Path().apply {
            moveTo(e, 0f)
            lineTo(w - e, 0f); cubicTo(w - c, 0f, w, c, w, e)
            lineTo(w, h - e); cubicTo(w, h - c, w - c, h, w - e, h)
            lineTo(e, h); cubicTo(c, h, 0f, h - c, 0f, h - e)
            lineTo(0f, e); cubicTo(0f, c, c, 0f, e, 0f)
            close()
        })
    }

    override fun equals(other: Any?) = other is Squircle && other.radius == radius
    override fun hashCode() = radius.hashCode()
}

object Shapes {
    // Pictures, and whatever there are many of, have plain rounded corners, which the graphics chip does by itself.
    val Hero = RoundedCornerShape(32.dp)
    val Photo = RoundedCornerShape(17.dp)
    val Thumb = RoundedCornerShape(14.dp)
    val Panel = Squircle(30.dp)
    val Card = RoundedCornerShape(24.dp)
    val Row = RoundedCornerShape(22.dp)
    /** Square buttons. */
    val Control = Squircle(15.dp)
    val Bar = Squircle(26.dp)
    val Tile = Squircle(13.dp)
    val Tag = Squircle(8.dp)
    val Pill = RoundedCornerShape(percent = 50)
}

@Composable
fun Label(
    text: String, modifier: Modifier = Modifier, style: TextStyle = Type.Body, color: Color = Tone.Ink, align: TextAlign = TextAlign.Start, lines: Int = 1, least: Int = 1,
) = BasicText(text, modifier, style.copy(textAlign = align), maxLines = lines, minLines = least, overflow = TextOverflow.Ellipsis, color = { color })

/** For colours that animate: they are read while drawing, so the text is never laid out again. */
@Composable
fun TintedLabel(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.Body, color: ColorProducer) =
    BasicText(text, modifier, style, maxLines = 1, softWrap = false, color = color)
