package io.creies.keel.core.design.charts

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.drawn
import io.creies.keel.core.design.effects.EaseOut
import io.creies.keel.core.design.effects.Solid
import io.creies.keel.core.design.effects.chartLight
import io.creies.keel.core.design.effects.glowRect
import io.creies.keel.core.design.effects.glowing
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.effects.solid
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.groove

/** How much of something there is, from 0 to 1. The words next to it say the same. */
@Composable
fun Gauge(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 6.dp, track: Color = groove) {
    val drawn = rememberDrawing("gauge")
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(finish.time(650), easing = EaseOut), label = "gauge")
    if (finish.chart.kind == ChartKind.Dots) return Canvas(modifier.solid(Solid.Drawing).fillMaxWidth().height(height)) { dots(shown * drawn(), color, track) }
    val light = chartLight
    if (light > 0) return Canvas(modifier.solid(Solid.Drawing).fillMaxWidth().height(height)) {
        val round = size.height / 2
        val full = Size(size.width * shown * drawn(), size.height)
        drawRoundRect(track, cornerRadius = CornerRadius(round))
        glowRect(color, Offset.Zero, full, round, light)
        drawRoundRect(color, size = full, cornerRadius = CornerRadius(round))
    }
    Canvas(modifier.solid(Solid.Drawing).fillMaxWidth().height(height).clip(CircleShape)) {
        drawRect(track)
        drawRoundRect(color, size = Size(size.width * shown * drawn(), size.height), cornerRadius = CornerRadius(size.height / 2))
    }
}

/** The same as a gauge, around a drawing. */
@Composable
fun Ring(fraction: Float, color: Color, modifier: Modifier = Modifier, size: Dp = 46.dp, content: @Composable () -> Unit) {
    val drawn = rememberDrawing("ring")
    val track = groove
    val inDots = finish.chart.kind == ChartKind.Dots
    val light = chartLight
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(finish.time(650), easing = EaseOut), label = "ring")
    Box(modifier.solid(Solid.Drawing).size(size), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            if (inDots) return@Canvas dotRing(shown * drawn(), color, track)
            val line = this.size.minDimension * 0.09f
            val box = Size(this.size.width - line, this.size.height - line)
            val start = Offset(line / 2, line / 2)
            drawArc(track, 0f, 360f, false, start, box, style = Stroke(line))
            if (shown > 0 && light > 0) glowing(light) { wider, alpha -> drawArc(color, -90f, 360f * shown * drawn(), false, start, box, alpha, Stroke(line * wider * 0.7f, cap = StrokeCap.Round)) }
            if (shown > 0) drawArc(color, -90f, 360f * shown * drawn(), false, start, box, style = Stroke(line, cap = StrokeCap.Round))
        }
        content()
    }
}

/** What each part takes of the whole, one next to the other. What is left has no color. */
@Composable
fun Portions(parts: List<Pair<Long, Tone>>, whole: Long, modifier: Modifier = Modifier) {
    if (whole <= 0) return
    val drawn = rememberDrawing("portions")
    val track = groove
    if (finish.chart.kind == ChartKind.Dots) return Canvas(modifier.solid(Solid.Drawing).fillMaxWidth().height(14.dp)) {
        val ends = parts.runningFold(0L) { all, (cents, _) -> all + cents }.drop(1)
        dots { i, count ->
            val at = (i + 0.5) / count
            parts.getOrNull(ends.indexOfFirst { at < it.toDouble() / whole }.takeIf { at < drawn() } ?: -1)?.second ?: Tone(track)
        }
    }
    Canvas(modifier.solid(Solid.Drawing).fillMaxWidth().height(14.dp).clip(CircleShape)) {
        drawRect(track)
        var x = 0f
        parts.forEach { (cents, tone) ->
            val wide = (size.width * (cents.toDouble() / whole)).toFloat() * drawn()
            drawRect(tone.color, Offset(x, 0f), Size((wide - 2.dp.toPx()).coerceAtLeast(2f), size.height))
            x += wide
        }
    }
}
