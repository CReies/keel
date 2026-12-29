package io.creies.keel.core.design.effects

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.theme.Adornments
import io.creies.keel.core.design.theme.Art
import io.creies.keel.core.design.theme.Colors
import io.creies.keel.core.design.theme.Dye
import io.creies.keel.core.design.theme.Ground
import io.creies.keel.core.design.theme.Moves
import io.creies.keel.core.design.theme.Palette
import io.creies.keel.core.design.theme.Piece
import io.creies.keel.core.design.theme.Scene
import io.creies.keel.core.design.theme.Theme
import io.creies.keel.core.design.theme.Wave
import io.creies.keel.core.design.theme.behind
import io.creies.keel.core.design.theme.drawingOf
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.design.theme.piecesOf
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** What there is to see, with the colors of the theme that is worn. Its drawings are only made when they are needed. */
@Stable
class Scenery(val scene: Scene, colors: Adornments, val page: Palette, val clock: Clock?, /** Of the theme that comes with it. */ val isOwn: Boolean) {
    val drawing by lazy(LazyThreadSafetyMode.NONE) { drawingOf(scene) }
    private val dyes by lazy(LazyThreadSafetyMode.NONE) {
        buildMap {
            put(Dye.Flake0, page.behind(colors.soft[0]))
            put(Dye.Flake1, page.behind(colors.soft[1]))
            listOf(Dye.Strong0, Dye.Strong1, Dye.Strong2, Dye.Strong3).zip(colors.strong) { dye, c -> put(dye, c) }
            put(Dye.Wood, colors.wood)
            put(Dye.Flame, colors.flame)
            put(Dye.Paper, page.paper)
            put(Dye.Sheet, page.sheet)
        }
    }

    fun color(dye: Dye, own: Color = Color.Unspecified) = dyes[dye] ?: own
    /** Without a clock it is a picture. */
    val isReady get() = clock?.started != false
}

val LocalScenery = staticCompositionLocalOf<Scenery?> { null }
val scenery: Scenery? @Composable get() = LocalScenery.current

@Composable
fun rememberScenery(theme: Theme, colors: Colors, dark: Boolean, scene: Scene?, clock: Clock?): Scenery? =
    remember(theme, colors, dark, scene, clock) { scene?.let { Scenery(it, theme.adornments.of(dark), theme.palette(colors, dark), clock, theme.season != null) } }

internal fun part(seconds: Float, takes: Float, phase: Float) = (seconds / takes + phase).let { it - kotlin.math.floor(it) }
private fun wave(part: Float) = sin(part * 2 * PI).toFloat()

private const val BURST = 1.4f

/** Its place and how much of it is seen at a time. Without effects, everything stays as it was drawn. */
private fun DrawScope.moving(p: Piece, s: Scenery, moves: Boolean, draw: DrawScope.(alpha: Float) -> Unit) {
    if (p.move == Moves.None || !moves || s.clock == null) return draw(p.alpha)
    val t = s.clock.seconds
    val at = Offset(p.x, p.y)
    when (p.move) {
        Moves.Spin -> withTransform({ rotate(t * 6 % 360, at) }) { draw(p.alpha) }
        Moves.Sway -> withTransform({ rotate(3 * wave(part(t, 6f, p.phase)), at) }) { draw(p.alpha) }
        Moves.Flicker -> wave(part(t, 1.7f, p.phase)).let { f -> withTransform({ scale(1 - f * 0.05f, 1 + f * 0.07f, at) }) { draw(p.alpha) } }
        Moves.Twinkle -> draw(p.alpha * part(t, 3f, p.phase).let { if (it < 0.6f) 1f else 1 - 0.65f * sin((it - 0.6f) / 0.4f * PI).toFloat() })
        Moves.Beat -> part(t, 3f, p.phase).let { b ->
            val grown = if (b < 0.4f) 1 + 0.08f * sin(b / 0.4f * PI).toFloat() else 1f
            withTransform({ scale(grown, grown, at) }) { draw(p.alpha) }
        }
        // Only once, for whoever has just opened Keel.
        Moves.Burst -> {
            val since = s.clock.greetedAt.let { if (it.isNaN()) 0f else (t - it - 0.3f - p.phase * 1.6f) / BURST }
            if (since <= 0f) return
            val grown = if (since >= 1f) 1f else 1 - (1 - since).pow(3)
            withTransform({ scale(grown, grown, at) }) { draw(p.alpha * min(1f, since / 0.3f)) }
        }
        Moves.None -> draw(p.alpha)
    }
}

/** In dp: whoever calls it has made the room. */
private fun DrawScope.pieces(list: List<Piece>, s: Scenery, moves: Boolean, own: Color = Color.Unspecified) = list.forEach { p ->
    val color = s.color(p.dye, own)
    moving(p, s, moves) { alpha ->
        when {
            p.fades -> p.path.getBounds().let { drawPath(p.path, Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), it.center, it.width / 2), alpha) }
            p.stroke > 0 -> drawPath(p.path, color, alpha, Stroke(p.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            else -> drawPath(p.path, color, alpha)
        }
    }
}

private fun DrawScope.art(a: Art, x: Float, y: Float, s: Scenery, moves: Boolean) = inDp(x, y) { pieces(a.pieces, s, moves) }

/** From there on, everything is in dp. `y` is where it was measured, in pixels. */
private inline fun DrawScope.inDp(x: Float, y: Float, draw: DrawScope.() -> Unit) {
    val unit = density
    withTransform({
        translate(x * unit, y)
        scale(unit, unit, Offset.Zero)
    }, draw)
}

const val TALL = 64f
private const val LONG = 60f

/** One after the other, wider than the page: they go the length of one and start again. */
private fun DrawScope.waves(list: List<Wave>, y: Float, s: Scenery, moves: Boolean) {
    val times = ceil(size.width / LONG.dp.toPx()).toInt() + 3
    list.forEach { w ->
        val path = Path().apply {
            moveTo(0f, w.y)
            repeat(times) {
                relativeQuadraticTo(15f, -12f, 30f, 0f)
                relativeQuadraticTo(15f, 12f, 30f, 0f)
            }
            lineTo(times * LONG, TALL)
            lineTo(0f, TALL)
            close()
        }
        val gone = if (moves && s.clock != null) s.clock.seconds * w.speed % LONG else 0f
        inDp(gone - w.phase - LONG, y) { drawPath(path, s.color(w.dye)) }
    }
    val end = y + TALL.dp.toPx() - 1
    if (end < size.height) drawRect(s.color(list.last().dye), Offset(0f, end), Size(size.width, size.height - end))
}

internal fun DrawScope.ground(g: Ground, y: Float, s: Scenery, moves: Boolean) {
    val wide = size.width / density
    if (g.waves.isNotEmpty()) waves(g.waves, y, s, moves)
    g.left?.let { art(it, 8f, y, s, moves) }
    g.middle?.let { art(it, (wide - it.width) / 2, y, s, moves) }
    g.right?.let { art(it, wide - it.width - 8, y, s, moves) }
}

/** Next to a leading figure, or to the first title. */
@Composable
fun Corner(modifier: Modifier = Modifier, height: Dp = 60.dp) {
    val s = scenery ?: return
    if (!s.scene.corner) return
    val moves = LocalEffects.current
    Canvas(modifier.solid(Solid.Drawing).size(height * 1.6f, height)) {
        if (s.isReady) scale(size.height / 60, Offset.Zero) { pieces(s.drawing.corner, s, moves) }
    }
}

/** Along the top, with its room. */
@Composable
fun Modifier.edged(): Modifier {
    val s = scenery
    if (s?.scene?.edge != true) return this
    val moves = LocalEffects.current
    return drawBehind {
        val a = s.drawing.edge ?: return@drawBehind
        if (s.isReady) clipRect(bottom = 30.dp.toPx()) { repeat(ceil(size.width / a.width.dp.toPx()).toInt()) { art(a, it * a.width, 0f, s, moves) } }
    }.padding(top = 18.dp)
}

/** Soft, always at the bottom of the screen, above the bar. */
@Composable
fun Floor(modifier: Modifier = Modifier) {
    val s = scenery ?: return
    val moves = LocalEffects.current
    if (s.scene != Scene.Winter && s.scene != Scene.Christmas && s.scene != Scene.Summer) return
    val under = below
    Canvas(modifier.fillMaxWidth().height(TALL.dp + under)) {
        if (!s.isReady) return@Canvas
        if (s.drawing.waves.isNotEmpty()) return@Canvas clipRect { waves(s.drawing.waves, 0f, s, moves) }
        scale(size.width / 390f, density, Offset.Zero) { pieces(s.drawing.drift, s, moves) }
        val end = TALL.dp.toPx() - 1
        s.drawing.drift.lastOrNull()?.let { if (under > 0.dp) drawRect(s.color(it.dye), Offset(0f, end), Size(size.width, size.height - end)) }
    }
}

/** On the small screens: a few of those that go by, still, and what goes next to the figure. */
fun Modifier.miniature(s: Scenery?): Modifier = if (s == null) this else drawBehind {
    val f = s.drawing.falls
    val wide = size.width / density
    scale(density, Offset.Zero) {
        seedsOf(9).forEachIndexed { i, own ->
            val k = flakeAt(f, i, own, 0f, 150f, 190f)
            withTransform({ translate(k.x, k.y); rotate(k.turn, Offset.Zero); scale(k.scale * 0.7f, k.scale * 0.7f, Offset.Zero) }) {
                pieces(piecesOf(k.shape), s, false, s.color(if (k.tone == 0) Dye.Flake0 else Dye.Flake1))
            }
        }
        withTransform({ translate(wide - 56, 8f); scale(0.52f, 0.52f, Offset.Zero) }) { pieces(s.drawing.corner, s, false) }
        s.drawing.edge?.let { a -> repeat(2) { withTransform({ scale(0.62f, 0.62f, Offset.Zero); translate(it * a.width, 0f) }) { pieces(a.pieces, s, false) } } }
    }
}
