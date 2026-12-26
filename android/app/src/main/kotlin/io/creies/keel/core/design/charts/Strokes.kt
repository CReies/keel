package io.creies.keel.core.design.charts

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.effects.glowRect
import io.creies.keel.core.design.effects.glowing
import io.creies.keel.core.design.theme.ChartKind
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A line that ends where its values end, even if another one goes further. `progress` is how much of it is drawn. What it is compared with is only a line. */
fun DrawScope.line(area: Area, values: List<Long>, color: Color, progress: Float, filled: Boolean = false, compared: Boolean = false) {
    if (values.isEmpty()) return
    val path = Path().apply {
        values.forEachIndexed { i, v -> if (i == 0) moveTo(area.x(i), area.y(v)) else lineTo(area.x(i), area.y(v)) }
    }
    val margin = 6.dp.toPx()
    clipRect(area.left - margin, 0f, area.left - margin + (area.width + margin * 2) * progress, size.height) {
        val glass = area.style.kind == ChartKind.Glass && !compared && values.size > 1
        if (glass || (filled && area.style.kind != ChartKind.Dots)) {
            val under = Path().apply {
                addPath(path)
                lineTo(area.x(values.lastIndex), area.bottom)
                lineTo(area.x(0), area.bottom)
                close()
            }
            if (glass) drawPath(under, Brush.verticalGradient(listOf(color.copy(alpha = 0.42f), color.copy(alpha = 0f)), area.top, area.bottom))
            else drawPath(under, color.copy(alpha = 0.12f))
        }
        if (area.light > 0 && !compared) glowing(area.light) { wider, alpha -> drawPath(path, color, alpha, Stroke(area.style.stroke.toPx() * wider, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        drawPath(path, color, style = Stroke(area.style.stroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dashOf(area.style)))
    }
}

fun DrawScope.cross(area: Area, index: Int, color: Color) =
    drawLine(color, Offset(area.x(index), area.top), Offset(area.x(index), area.bottom), 1.dp.toPx())

fun DrawScope.dot(area: Area, index: Int, value: Long?, color: Color, paper: Color) {
    val at = Offset(area.x(index), area.y(value ?: return))
    if (area.light > 0) drawCircle(Brush.radialGradient(0.35f to color.copy(alpha = area.light), 1f to color.copy(alpha = 0f), center = at, radius = 15.dp.toPx()), 15.dp.toPx(), at)
    drawCircle(paper, 7.dp.toPx(), at)
    drawCircle(color, 5.dp.toPx(), at)
}

/** A piece of colored glass, clearer toward the axis. */
fun paneOf(color: Color, top: Float, bottom: Float, up: Boolean = true): Brush {
    val ends = listOf(color.copy(alpha = color.alpha * 0.55f), color.copy(alpha = color.alpha * 0.18f))
    return Brush.verticalGradient(if (up) ends else ends.reversed(), top, max(top + 1, bottom))
}

/** From zero, rounded only at its end. `side` is -1 on the left of the slot, 1 on the right and 0 for one that has it all. */
fun DrawScope.bar(area: Area, index: Int, value: Long, side: Int, color: Color, progress: Float, dot: Dot = Dot.Solid) {
    if (value == 0L) return
    val gap = 1.dp.toPx()
    val width = if (side == 0) min(area.slot * 0.62f, 24.dp.toPx()) else min(area.slot * 0.36f, 18.dp.toPx())
    val zero = area.y(0)
    val end = zero + (area.y(value) - zero) * progress
    val left = area.x(index) + if (side < 0) -gap - width else if (side > 0) gap else -width / 2
    if (area.style.kind == ChartKind.Dots) return dotColumn(left + width / 2, zero, end, width, color, dot)
    val round = if (area.style.kind == ChartKind.Round) CornerRadius(min(area.style.corner.toPx(), min(width, abs(end - zero)) / 2)) else CornerRadius(min(area.style.corner.toPx(), abs(end - zero)))
    val none = if (area.style.kind == ChartKind.Round) round else CornerRadius.Zero
    val up = value > 0
    val shape = RoundRect(
        Rect(Offset(left, min(zero, end)), Size(width, abs(end - zero))),
        topLeft = if (up) round else none, topRight = if (up) round else none,
        bottomRight = if (up) none else round, bottomLeft = if (up) none else round,
    )
    val piece = Path().apply { addRoundRect(shape) }
    val line = if (area.style.kind == ChartKind.Lit) 2.dp.toPx() else 1.5.dp.toPx()
    when (area.style.kind) {
        ChartKind.Lit -> {
            if (dot == Dot.Solid) glowRect(color, Offset(shape.left, shape.top), Size(shape.width, shape.height), area.style.corner.toPx(), area.light * color.alpha)
            // What comes in is only an outline: it is told apart without its color.
            if (dot == Dot.Ring) clipPath(piece) { drawPath(piece, color, style = Stroke(line * 2)) } else drawPath(piece, color)
        }
        ChartKind.Glass -> {
            drawPath(piece, paneOf(color, min(zero, end), max(zero, end), up))
            clipPath(piece) { drawPath(piece, color, style = Stroke(line * 2)) }
        }
        else -> drawPath(piece, color)
    }
}
