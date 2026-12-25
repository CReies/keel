package io.creies.keel.core.design.effects

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas as Painter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.theme.Dye
import io.creies.keel.core.design.theme.Falls
import io.creies.keel.core.design.theme.Scene
import io.creies.keel.core.design.theme.Shape
import io.creies.keel.core.design.theme.piecesOf
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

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
