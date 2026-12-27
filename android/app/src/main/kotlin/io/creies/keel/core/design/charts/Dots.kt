package io.creies.keel.core.design.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as Painter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.effects.Solid
import io.creies.keel.core.design.effects.solid
import io.creies.keel.core.design.effects.stains
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.ChartStyle
import io.creies.keel.core.design.theme.Palette
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** With few colors, things are also told apart by the shape of their dots. */
enum class Dot { Solid, Ring, Small }

private val DOTS_OF_HUES = listOf(Dot.Solid, Dot.Solid, Dot.Ring, Dot.Solid, Dot.Ring, Dot.Ring, Dot.Small, Dot.Small)

/** The rest, which has no hue, is small. The web does the same. */
fun dotOf(hue: Int?) = if (hue == null) Dot.Small else DOTS_OF_HUES[hue % DOTS_OF_HUES.size]

/** What paints a part of a chart. The shape only counts in the theme that draws with dots. */
@Immutable
class Tone(val color: Color, val dot: Dot = Dot.Solid)

fun Palette.toneOf(hue: Int?) = Tone(hue?.let { hues[it % hues.size] } ?: border, dotOf(hue))

/** How many of `count` dots are filled: something always has at least one. */
fun litOf(fraction: Float, count: Int) = if (fraction <= 0f) 0 else ceil(fraction * count - 0.001f).toInt().coerceIn(1, count)

fun DrawScope.mark(at: Offset, radius: Float, color: Color, dot: Dot = Dot.Solid, alpha: Float = 1f) = when (dot) {
    Dot.Solid -> drawCircle(color, radius, at, alpha)
    Dot.Small -> drawCircle(color, radius * 0.6f, at, alpha)
    Dot.Ring -> {
        val line = radius * 0.5f
        drawCircle(color, radius - line / 2, at, alpha, Stroke(line))
    }
}

private val PITCH = 10.dp
private val DOT = 7.dp

/** A row of dots from edge to edge. `toneAt` says how each one is, from its place among all. */
fun DrawScope.dots(toneAt: (index: Int, count: Int) -> Tone) {
    val count = max(1, (size.width / PITCH.toPx()).roundToInt())
    val step = size.width / count
    val radius = min(size.height, DOT.toPx()) / 2
    repeat(count) { i ->
        val tone = toneAt(i, count)
        mark(Offset(step * (i + 0.5f), size.height / 2), radius, tone.color, tone.dot)
    }
}

/** The same as a gauge, in dots. */
fun DrawScope.dots(fraction: Float, color: Color, track: Color) {
    val (on, off) = Tone(color) to Tone(track)
    dots { i, count -> if (i < litOf(fraction, count)) on else off }
}

/** Around a drawing. */
fun DrawScope.dotRing(fraction: Float, color: Color, track: Color) {
    val radius = size.minDimension * 0.045f
    val around = size.minDimension / 2 - radius
    val count = (2 * PI * around / (radius * 3)).toInt()
    val lit = litOf(fraction, count)
    repeat(count) { i ->
        val turn = 2 * PI * i / count
        mark(Offset(center.x + (sin(turn) * around).toFloat(), center.y - (cos(turn) * around).toFloat()), radius, if (i < lit) color else track)
    }
}

/** One over the other from `zero`, up or down. */
fun DrawScope.dotColumn(x: Float, zero: Float, end: Float, width: Float, color: Color, dot: Dot = Dot.Solid) {
    val radius = min(width, 8.dp.toPx()) / 2
    val step = radius * 2.5f
    val tall = if (end < zero) zero - end else end - zero
    val way = if (end < zero) -1 else 1
    repeat(ceil(tall / step - 0.05f).toInt()) { i -> mark(Offset(x, zero + way * step * (i + 0.5f)), radius, color, dot) }
}

/** For a line of this width: dots in the theme that has them, and nothing for the others. */
fun DrawScope.dashOf(style: ChartStyle, width: Dp = style.stroke): PathEffect? =
    if (style.kind == ChartKind.Dots) PathEffect.dashPathEffect(floatArrayOf(0.1f, width.toPx() * 2)) else null

@Composable
fun DotMark(tone: Tone, size: Dp, modifier: Modifier = Modifier) = Canvas(modifier.solid(Solid.Drawing).size(size)) { mark(center, this.size.minDimension / 2, tone.color, tone.dot) }

/** The page of the theme that has a grid, or the colors behind the glass. It is a small picture that repeats: drawing it costs the same as a color. */
@Composable
fun Modifier.grid(): Modifier {
    if (finish.cards == Cards.Glass) return stains()
    val every = finish.grid
    if (every == 0.dp) return this
    val dotColor = palette.rule.copy(alpha = 0.55f).compositeOver(palette.paper)
    return drawWithCache {
        val side = every.toPx().roundToInt().coerceAtLeast(1)
        val tile = ImageBitmap(side, side)
        Painter(tile).drawCircle(Offset(side / 2f, side / 2f), 1.1.dp.toPx(), Paint().apply { color = dotColor; isAntiAlias = true })
        val brush = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
        onDrawBehind { drawRect(brush, size = Size(size.width, size.height)) }
    }
}
