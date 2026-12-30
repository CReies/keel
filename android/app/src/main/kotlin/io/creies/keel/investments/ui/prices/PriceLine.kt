package io.creies.keel.investments.ui.prices

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.charts.dashOf
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.effects.Solid
import io.creies.keel.core.design.effects.chartLight
import io.creies.keel.core.design.effects.glowing
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.effects.solid
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.daysBetween
import io.creies.keel.core.format.shortDate
import io.creies.keel.investments.domain.AssetDetail

/** How the value of the unit has moved. It only says the shape: the figures are above. */
@Composable
internal fun PriceLine(d: AssetDetail, modifier: Modifier) {
    val color = palette.chart(palette.inflow)
    val chart = finish.chart
    val stroke = chart.stroke * 1.25f
    val light = chartLight
    val drawn = rememberDrawing("price ${d.asset.id}")
    val points = remember(d.prices) { d.prices.take(120).reversed().map { it.date to it.price.toDouble() } }
    val low = points.minOf { it.second }
    val high = points.maxOf { it.second }
    val days = daysBetween(points.first().first, points.last().first).coerceAtLeast(1)
    Column(modifier, Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.solid(Solid.Drawing).fillMaxWidth().height(72.dp)) {
            val path = Path()
            val dash = dashOf(chart, stroke)
            points.forEachIndexed { i, (date, price) ->
                val x = size.width * daysBetween(points.first().first, date) / days * drawn()
                val part = if (high > low) ((price - low) / (high - low)).toFloat() else 0.5f
                val y = size.height - 4.dp.toPx() - (size.height - 8.dp.toPx()) * part
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            if (light > 0) glowing(light) { wider, alpha -> drawPath(path, color, alpha, Stroke(stroke.toPx() * wider, cap = StrokeCap.Round)) }
            drawPath(path, color, style = Stroke(stroke.toPx(), cap = StrokeCap.Round, pathEffect = dash))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Muted(shortDate(points.first().first))
            Muted(shortDate(points.last().first))
        }
    }
}
