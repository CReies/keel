package io.creies.keel.companion.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import io.creies.keel.companion.domain.DOOR
import io.creies.keel.core.design.theme.Palette
import io.creies.keel.core.design.theme.palette

/** The same drawing as in the web, on 64 by 64. */
private val FRAME = PathParser().parsePathString("M6 62V31a26 26 0 0 1 52 0v31z").toPath()
private val INSIDE = PathParser().parsePathString("M12 62V31a20 20 0 0 1 40 0v31z").toPath()
private val HINGE = Offset(12f, 0f)
private val DARK = Color(0xff0b0b0b)

/** Where it is taken to be put away, and whoever is held. They go over the page and the bar. */
@Composable
internal fun Doorway(den: Den) {
    val seen by animateFloatAsState(if (den.isDoorSeen) 1f else 0f, label = "door")
    val open by animateFloatAsState(if (den.isDoorOpen) 1f else 0f, label = "leaf")
    val colors = palette
    Canvas(Modifier.fillMaxSize()) {
        if (seen > 0) drawDoor(den, seen, open, colors)
        den.carried?.invoke(this)
    }
}

private fun DrawScope.drawDoor(den: Den, seen: Float, open: Float, colors: Palette) {
    val pixels = density
    val half = (DOOR / 2).toFloat()
    val grown = (0.6f + 0.4f * seen) * (1 + 0.15f * open)
    val left = den.door.x.toFloat() * pixels - half * pixels
    val top = den.door.y.toFloat() * pixels - half * pixels
    withTransform({
        translate(left, top)
        scale(pixels, pixels, Offset.Zero)
        scale(grown, grown, Offset(half, half))
    }) {
        drawPath(FRAME, colors.ink, seen)
        drawPath(FRAME, colors.paper, seen, Stroke(3f))
        drawPath(INSIDE, DARK, seen)
        scale(1 - 0.78f * open, 1f, HINGE) {
            drawPath(INSIDE, colors.fill, seen)
            drawCircle(colors.onFill, 2.6f, Offset(45f, 42f), seen)
        }
    }
}
