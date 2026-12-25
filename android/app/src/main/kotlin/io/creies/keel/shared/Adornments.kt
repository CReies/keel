package io.creies.keel.shared

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as Painter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What there is to see around the page: always behind, and nobody touches it. What passes behind a text is soft; the
 * strong colors have a room of their own. The drawings are in `Drawings.kt`, in dp, made from `themes/adornments.json`.
 */
enum class Dye { Own, Flake0, Flake1, Strong0, Strong1, Strong2, Strong3, Wood, Flame, Paper, Sheet }
enum class Moves { None, Spin, Twinkle, Flicker, Sway, Beat, Burst }

/** `stroke` is how wide its line is; without it, it is filled. `x` and `y` are where it moves from. */
class Piece(
    val d: String, val dye: Dye, val stroke: Float = 0f, val alpha: Float = 1f, /** From its center to nothing. */ val fades: Boolean = false,
    val move: Moves = Moves.None, val x: Float = 0f, val y: Float = 0f, val phase: Float = 0f,
) {
    val path: Path by lazy(LazyThreadSafetyMode.NONE) { PathParser().parsePathString(d).toPath() }
}

class Art(val width: Float, val pieces: List<Piece>)
class Wave(val y: Float, val dye: Dye, val phase: Float, val speed: Float)
class Reach(private val from: Float, val to: Float) {
    fun at(part: Float) = from + (to - from) * part
}

/** In dp, seconds and degrees. `count` is for a screen of 390 by 844. */
class Falls(
    val shapes: List<Shape>, val count: Int, val size: Map<Shape, Reach>, val speed: Reach, val wind: Reach,
    val swayX: Float, val swayY: Float, val spin: Float, val tilt: Float,
)
class Ground(val left: Art? = null, val middle: Art? = null, val right: Art? = null, val waves: List<Wave> = emptyList())
class Drawing(
    val falls: Falls, val drift: List<Piece> = emptyList(), val waves: List<Wave> = emptyList(),
    val corner: List<Piece> = emptyList(), val edge: Art? = null, val ground: Ground? = null,
)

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

private fun part(seconds: Float, takes: Float, phase: Float) = (seconds / takes + phase).let { it - kotlin.math.floor(it) }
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

private fun DrawScope.ground(g: Ground, y: Float, s: Scenery, moves: Boolean) {
    val wide = size.width / density
    if (g.waves.isNotEmpty()) waves(g.waves, y, s, moves)
    g.left?.let { art(it, 8f, y, s, moves) }
    g.middle?.let { art(it, (wide - it.width) / 2, y, s, moves) }
    g.right?.let { art(it, wide - it.width - 8, y, s, moves) }
}

/** The room that is kept for the ground, where a page ends. */
private val groundRoom: Dp @Composable get() = if (scenery?.scene?.ground == true) (TALL + 8).dp else 0.dp

/** A page that goes down. It ends with the ground, if there is one: below what there is to read, and never behind it. */
@Composable
fun Page(
    modifier: Modifier, bottom: Dp, state: LazyListState = rememberLazyListState(), sides: Dp = 0.dp, gap: Dp = 0.dp,
    content: LazyListScope.() -> Unit,
) {
    val s = scenery
    val moves = LocalEffects.current
    val under = below
    val drawn = if (s?.scene?.ground != true) modifier else modifier.drawBehind {
        if (!s.isReady) return@drawBehind
        val page = state.layoutInfo
        val last = page.visibleItemsInfo.lastOrNull() ?: return@drawBehind
        if (last.index != page.totalItemsCount - 1) return@drawBehind
        val end = max((last.offset + last.size + page.afterContentPadding).toFloat(), size.height)
        val y = end - (under + TALL.dp).toPx()
        if (y < size.height) clipRect { ground(s.drawing.ground ?: return@clipRect, y, s, moves) }
    }
    LazyColumn(drawn, state, PaddingValues(sides, 0.dp, sides, bottom + under + groundRoom), verticalArrangement = Arrangement.spacedBy(gap), content = content)
}

/** The same, for the content of a page that is all there from the start. After `verticalScroll`. */
@Composable
fun Modifier.ends(bottom: Dp): Modifier {
    val s = scenery
    val moves = LocalEffects.current
    val under = below
    val drawn = if (s?.scene?.ground != true) this else drawBehind {
        if (s.isReady) s.drawing.ground?.let { ground(it, size.height - (under + TALL.dp).toPx(), s, moves) }
    }
    return drawn.padding(bottom = bottom + under + groundRoom)
}

/** Next to a leading figure, or to the first title. */
@Composable
fun Corner(modifier: Modifier = Modifier, height: Dp = 60.dp) {
    val s = scenery ?: return
    if (!s.scene.corner) return
    val moves = LocalEffects.current
    Canvas(modifier.size(height * 1.6f, height)) {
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

private const val PHONE = 390f * 844f
private const val MOST = 110
/** What goes in on one side has left the other. */
private const val MARGIN = 28f

/** The web does the same in `falls.ts`. */
class Flake(val shape: Shape, val tone: Int, val x: Float, val y: Float, val scale: Float, val turn: Float)

fun countOf(f: Falls, width: Float, height: Float) = min(MOST, (f.count * width * height / PHONE).roundToInt())

/** Always the same: nothing jumps when the size changes or when it starts again. */
fun seedsOf(count: Int): List<FloatArray> {
    var seed = 7L
    return List(count) { FloatArray(6) { (seed * 16807 % 2147483647).let { seed = it; (it / 2147483647.0).toFloat() } } }
}

/** Where one of them is after some seconds. */
fun flakeAt(f: Falls, i: Int, seeds: FloatArray, seconds: Float, width: Float, height: Float): Flake {
    fun around(v: Float, size: Float) = v.mod(size) - MARGIN
    val shape = f.shapes[i % f.shapes.size]
    val wave = seconds * (0.6 + 0.5 * seeds[3]) + seeds[5] * 2 * PI
    return Flake(
        shape, i % 2,
        around(seeds[0] * (width + 2 * MARGIN) + f.wind.at(seeds[4]) * seconds + f.swayX * sin(wave).toFloat(), width + 2 * MARGIN),
        around(seeds[1] * (height + 2 * MARGIN) + f.speed.at(seeds[3]) * seconds + f.swayY * cos(wave).toFloat(), height + 2 * MARGIN),
        f.size.getValue(shape).at(seeds[2]),
        ((seeds[5] - 0.5f) * 2 * f.tilt + (seeds[4] - 0.5f) * 2 * f.spin * seconds) % 360,
    )
}

/** Each shape is painted once: moving a picture costs much less than drawing it. */
private fun pictureOf(shape: Shape, scale: Float, color: Color, s: Scenery): ImageBitmap {
    val reach = ceil(when (shape) { Shape.Dot -> 1.2f; Shape.Bat -> 20f; else -> 18f } * scale)
    val picture = ImageBitmap((reach * 2).toInt(), (reach * 2).toInt())
    val canvas = Painter(picture)
    canvas.translate(reach, reach)
    canvas.scale(scale, scale)
    val paint = Paint().apply { isAntiAlias = true }
    piecesOf(shape).forEach { p ->
        paint.color = s.color(p.dye, color)
        paint.style = if (p.stroke > 0) PaintingStyle.Stroke else PaintingStyle.Fill
        paint.strokeWidth = p.stroke
        paint.strokeCap = StrokeCap.Round
        paint.strokeJoin = StrokeJoin.Round
        canvas.drawPath(p.path, paint)
    }
    return picture
}

/** Large and soft: where, how big, and when each one starts. */
private class Burst(val x: Float, val y: Float, val size: Float, val start: Float)
private val BURSTS = listOf(Burst(0.24f, 0.2f, 90f, 0.3f), Burst(0.78f, 0.34f, 120f, 0.9f), Burst(0.4f, 0.52f, 100f, 1.5f), Burst(0.85f, 0.7f, 80f, 2.1f), Burst(0.18f, 0.76f, 110f, 2.6f))

private fun DrawScope.greeting(s: Scenery, since: Float) = BURSTS.forEachIndexed { i, b ->
    val part = (since - b.start) / 1.8f
    if (part <= 0 || part >= 1) return@forEachIndexed
    val far = b.size.dp.toPx() * (1 - (1 - part).pow(3))
    val at = Offset(size.width * b.x, size.height * b.y)
    val color = s.color(if (i % 2 == 0) Dye.Flake0 else Dye.Flake1)
    repeat(16) { k ->
        val to = Offset(cos(k * PI / 8).toFloat(), sin(k * PI / 8).toFloat())
        drawLine(color, at + to * (far * 0.5f), at + to * far, 3.dp.toPx(), StrokeCap.Round, alpha = 1 - part.pow(3))
    }
}

/** What goes by behind everything. */
@Composable
fun Falling() {
    val s = scenery ?: return
    val clock = s.clock ?: return
    if (!LocalEffects.current || !clock.started) return
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val f = s.drawing.falls
        val wide = size.width / density
        val high = size.height / density
        val unit = density
        val seeds = seedsOf(countOf(f, wide, high))
        val pictures = listOf(Dye.Flake0, Dye.Flake1).map { dye -> f.shapes.distinct().associateWith { pictureOf(it, f.size.getValue(it).to * density, s.color(dye), s) } }
        onDrawBehind {
            val t = clock.seconds
            if (s.scene == Scene.Fireworks && !clock.greetedAt.isNaN()) greeting(s, t - clock.greetedAt)
            seeds.forEachIndexed { i, own ->
                val k = flakeAt(f, i, own, t, wide, high)
                val picture = pictures[k.tone].getValue(k.shape)
                val grown = k.scale / f.size.getValue(k.shape).to
                withTransform({ translate(k.x * unit, k.y * unit); rotate(k.turn, Offset.Zero); scale(grown, grown, Offset.Zero) }) {
                    drawImage(picture, Offset(-picture.width / 2f, -picture.height / 2f))
                }
            }
        }
    })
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
