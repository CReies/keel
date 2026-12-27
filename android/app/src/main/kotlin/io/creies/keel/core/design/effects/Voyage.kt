package io.creies.keel.core.design.effects

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import kotlin.math.PI
import kotlin.math.sin

/** The hull of `web/public/icon.svg`, on its 512 by 512. */
const val HULL = "M96 176h320M96 176c0 112 64 176 160 192c96-16 160-80 160-192M256 176v256"
private const val INSIDE = "M96 176c0 112 64 176 160 192c96-16 160-80 160-192z"
private const val SAILS = "M280 24v128h136zM232 56v96H120z"
private const val PAUSE = 700L

/** Says when something was tapped `needed` times in a row, and starts over. `now` in milliseconds. */
class Taps(private val needed: Int) {
    private var count = 0
    private var last = 0L

    fun tap(now: Long): Boolean {
        count = if (count > 0 && now - last < PAUSE) count + 1 else 1
        last = now
        if (count < needed) return false
        count = 0
        return true
    }
}

/** How many times the ship of the logo was sent to sail. */
class Harbor {
    var departures by mutableIntStateOf(0)
        private set

    fun depart() {
        departures++
    }

    fun arrive() {
        departures = 0
    }
}

val LocalHarbor = staticCompositionLocalOf { Harbor() }

private fun pathOf(text: String): Path = addPathNodes(text).toPath()

/** It crosses the screen once, over everything and in the way of nothing. */
@Composable
fun Voyage(modifier: Modifier = Modifier) {
    val harbor = LocalHarbor.current
    if (harbor.departures == 0) return
    val p = palette
    val duration = finish.time(7000)
    val way = remember { Animatable(0f) }
    val hull = remember { pathOf(HULL) }
    val inside = remember { pathOf(INSIDE) }
    val sails = remember { pathOf(SAILS) }
    LaunchedEffect(harbor) {
        way.animateTo(1f, tween(duration, easing = LinearEasing))
        harbor.arrive()
    }
    Canvas(modifier.fillMaxWidth().height(110.dp).testTag("voyage")) {
        val boat = 104.dp.toPx()
        val line = Stroke(36f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val t = way.value
        clipRect {
            translate(-boat + (size.width + boat) * t, 2.dp.toPx()) {
                rotate(3f * sin(t * 8 * PI).toFloat(), Offset(boat / 2, boat * 0.7f)) {
                    scale(boat / 512, Offset.Zero) {
                        drawPath(sails, p.accent)
                        drawPath(inside, p.paper)
                        drawPath(hull, p.ink, style = line)
                    }
                }
            }
            val step = 30.dp.toPx()
            val sea = Path()
            var x = -2 * step + (t * 10 % 1f) * 2 * step
            sea.moveTo(x, size.height - 16.dp.toPx())
            while (x < size.width) {
                sea.relativeQuadraticTo(step / 2, -10.dp.toPx(), step, 0f)
                sea.relativeQuadraticTo(step / 2, 10.dp.toPx(), step, 0f)
                x += 2 * step
            }
            drawPath(sea, p.accent, style = Stroke(3.dp.toPx()))
        }
    }
}
