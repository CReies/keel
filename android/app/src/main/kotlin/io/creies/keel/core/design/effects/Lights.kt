package io.creies.keel.core.design.effects

import android.graphics.BlurMaskFilter
import android.os.PowerManager
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.Feel
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.isDark
import io.creies.keel.core.design.theme.palette
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// What the themes made of light have: Neón, with edges that shine, and Cristal, with pieces that let the background through.

/** How strong the light around something is. By day it is only a trace. */
val haloAlpha: Float @Composable get() = if (isDark) 0.55f else 0.28f

/** The one around the marks of a chart, in the theme that has it. */
val chartLight: Float @Composable get() = if (finish.chart.kind == ChartKind.Lit) haloAlpha else 0f

/** A soft color around a piece, never behind it: some let it through. */
fun Modifier.halo(color: Color, radius: Dp, corner: Dp, down: Dp = 0.dp): Modifier {
    if (radius <= 0.dp || color.alpha == 0f) return this
    return drawWithCache {
        val round = min(corner.toPx(), size.minDimension / 2)
        val piece = Path().apply { addRoundRect(RoundRect(size.toRect(), CornerRadius(round))) }
        val paint = Paint().apply {
            this.color = color
            nativePaint.maskFilter = BlurMaskFilter(radius.toPx(), BlurMaskFilter.Blur.NORMAL)
        }
        val shift = down.toPx()
        onDrawBehind {
            clipPath(piece, ClipOp.Difference) {
                drawIntoCanvas { it.drawRoundRect(0f, shift, size.width, size.height + shift, round, round, paint) }
            }
        }
    }
}

/** The edge of a piece of glass. */
val shine: Color @Composable get() = Color.White.copy(alpha = if (isDark) 0.3f else 0.95f)

/** Goes along the top edge of a piece of glass while the page moves. */
@Composable
fun Modifier.gleam(): Modifier {
    if (finish.cards != Cards.Glass) return this
    var at by remember { mutableFloatStateOf(0f) }
    val inset = finish.corners.card / 2
    return onGloballyPositioned {
        var root = it
        while (true) root = root.parentLayoutCoordinates ?: break
        at = (it.positionInRoot().y / max(1, root.size.height)).coerceIn(0f, 1f)
    }.drawWithContent {
        drawContent()
        val room = size.width - inset.toPx() * 2
        val wide = room * 0.4f
        val x = inset.toPx() + (room - wide) * (1 - at)
        drawRect(Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0f)), x, x + wide), Offset(x, 0f), Size(wide, 1.dp.toPx()))
    }
}

private class Stain(val x: Float, val y: Float, val reach: Float)
private val STAINS = listOf(Stain(0.12f, 0.08f, 0.42f), Stain(0.95f, 0.26f, 0.44f), Stain(0.08f, 0.62f, 0.44f), Stain(0.92f, 0.88f, 0.46f))

/** Colors that fade into each other. `reach` is a part of the way to the farthest corner, as in the web. */
fun stainsOf(colors: List<Color>, size: Size): List<Brush> = STAINS.zip(colors) { s, color ->
    val at = Offset(size.width * s.x, size.height * s.y)
    val far = hypot(max(at.x, size.width - at.x), max(at.y, size.height - at.y))
    Brush.radialGradient(listOf(color, color.copy(alpha = 0f)), at, max(1f, far * s.reach))
}.reversed()

@Composable
fun Modifier.stains(): Modifier {
    val colors = palette.soft
    return drawWithCache {
        val all = stainsOf(colors, size)
        onDrawBehind { all.forEach { drawRect(it) } }
    }
}

/** What is drawn on a page, so that a piece of glass over it can show it blurred. */
class Behind(val layer: GraphicsLayer) {
    var at = Offset.Zero
    var window = Size.Zero
}

/** Without it, the glass is almost solid: with the battery saver, and in the other themes. */
@Composable
fun rememberBehind(place: Any): Behind? {
    val power = LocalContext.current.getSystemService(PowerManager::class.java)
    val saves = remember(place) { power?.isPowerSaveMode == true }
    val layer = rememberGraphicsLayer()
    val behind = remember(layer) { Behind(layer) }
    return behind.takeIf { finish.blur > 0.dp && !saves }
}

fun Modifier.seenBehind(behind: Behind?): Modifier = if (behind == null) this else onGloballyPositioned {
    var root = it
    while (true) root = root.parentLayoutCoordinates ?: break
    behind.at = it.positionInRoot()
    behind.window = Size(root.size.width.toFloat(), root.size.height.toFloat())
}.drawWithContent {
    behind.layer.record { this@drawWithContent.drawContent() }
    drawLayer(behind.layer)
}

/** A piece of glass that stays while the page goes by behind it. */
@Composable
fun Modifier.pane(behind: Behind?, corner: Dp): Modifier {
    val p = palette
    val blur = finish.blur
    val edge = shine
    val layer = rememberGraphicsLayer()
    var here by remember { mutableStateOf(Offset.Zero) }
    val solid = p.sheet.copy(alpha = if (behind == null) 0.95f else 0.8f)
    return halo(p.ink.copy(alpha = if (isDark) 0f else 0.14f), 12.dp, corner, 6.dp)
        .onGloballyPositioned { here = it.positionInRoot() }
        .drawBehind {
            val round = min(corner.toPx(), size.minDimension / 2)
            val piece = Path().apply { addRoundRect(RoundRect(size.toRect(), CornerRadius(round))) }
            if (behind != null) {
                val soft = blur.toPx()
                layer.renderEffect = BlurEffect(soft, soft, TileMode.Clamp)
                val at = here
                layer.record(size = IntSize(size.width.roundToInt(), size.height.roundToInt())) {
                    // The page has no background of its own: behind it are the colors of the window.
                    drawRect(p.paper)
                    translate(-at.x, -at.y) { stainsOf(p.soft, behind.window).forEach { drawRect(it, size = behind.window) } }
                    translate(behind.at.x - at.x, behind.at.y - at.y) { drawLayer(behind.layer) }
                }
                layer.topLeft = IntOffset.Zero
                clipPath(piece) { drawLayer(layer) }
            }
            drawPath(piece, solid)
            val line = 1.dp.toPx()
            drawRoundRect(edge, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(round - line / 2), style = Stroke(line))
        }
}

/** How much of a screen the bar at the bottom covers, in the theme where it floats: what moves ends above it. */
val LocalBelow = staticCompositionLocalOf { 0.dp }
val below: Dp @Composable get() = LocalBelow.current

/** Its color, for the titles of what is lit. */
val LocalEdge = staticCompositionLocalOf { Color.Unspecified }
val titleColor: Color @Composable get() = LocalEdge.current

/** When Keel was opened. Only then it greets. */
private val openedAt = SystemClock.elapsedRealtime()
private const val GREETING = 2500L

/** Like a tube when it is turned on, only when Keel opens. It never waits: what is there can be read and touched. */
@Composable
fun Modifier.turningOn(): Modifier {
    val starts = finish.feel == Feel.Spark && LocalEffects.current && remember { SystemClock.elapsedRealtime() - openedAt < GREETING }
    if (!starts) return this
    val light = remember { Animatable(0.35f) }
    LaunchedEffect(Unit) {
        light.animateTo(1f, keyframes {
            durationMillis = 620
            1f at 75
            0.5f at 150
            1f at 280
            0.8f at 370
        })
    }
    return graphicsLayer { alpha = light.value }
}

/** The light around a line that is drawn: the same line, wider and fainter. */
inline fun glowing(alpha: Float, draw: (wider: Float, alpha: Float) -> Unit) {
    for (step in 6 downTo 1) draw(1 + step * 0.75f, alpha * 0.13f)
}

/** The light around a bar. */
fun DrawScope.glowRect(color: Color, at: Offset, size: Size, corner: Float, alpha: Float) {
    if (size.width <= 0 || size.height <= 0) return
    for (step in 6 downTo 1) {
        val far = step * 1.dp.toPx()
        drawRoundRect(color, Offset(at.x - far, at.y - far), Size(size.width + far * 2, size.height + far * 2), CornerRadius(corner + far), alpha = alpha * 0.12f)
    }
}
