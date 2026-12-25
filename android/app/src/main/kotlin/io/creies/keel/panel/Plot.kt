package io.creies.keel.panel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.creies.keel.core.format.compact
import io.creies.keel.shared.ChartKind
import io.creies.keel.shared.ChartStyle
import io.creies.keel.shared.Dot
import io.creies.keel.shared.DotMark
import io.creies.keel.shared.LocalHidden
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Tone
import io.creies.keel.shared.chartLight
import io.creies.keel.shared.dashOf
import io.creies.keel.shared.dotColumn
import io.creies.keel.shared.finish
import io.creies.keel.shared.glowRect
import io.creies.keel.shared.glowing
import io.creies.keel.shared.palette
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** On the right, in pixels, so the last point is not cut at the edge. */
private const val INSET = 14f

/** Where the values fall inside a chart. */
class Area(val left: Float, val top: Float, val width: Float, val height: Float, private val scale: Scale, val count: Int, private val slots: Boolean, val style: ChartStyle, /** How strong the light around what is drawn is. */ val light: Float = 0f) {
    val right get() = left + width
    val bottom get() = top + height
    val slot get() = width / count

    /** The middle of its slot or, on a line, from edge to edge. */
    fun x(i: Int) = left + if (slots) slot * (i + 0.5f) else if (count > 1) width * i / (count - 1) else 0f
    fun y(value: Long) = top + scale.heightOf(value) * height
    fun indexAt(x: Float): Int {
        val at = (x - left) / width
        return (if (slots) floor(at * count).toInt() else (at * (count - 1)).roundToInt()).coerceIn(0, count - 1)
    }
}

/**
 * The frame of a chart: axis, grid and the position being read. It is chosen by touching it or sliding over it,
 * and whoever draws it writes that position below, in full.
 */
@Composable
fun Plot(
    scale: Scale,
    count: Int,
    index: Int,
    onIndex: (Int) -> Unit,
    label: String,
    /** What the chosen position says, for whoever does not see it. */
    text: String,
    start: String,
    end: String,
    slots: Boolean = false,
    draw: DrawScope.(Area) -> Unit,
) {
    val p = palette
    val hidden = LocalHidden.current
    val haptic = LocalHapticFeedback.current
    val chart = finish.chart
    val light = chartLight
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall.copy(color = p.muted)
    val marks = remember(scale, hidden, small) { scale.marks.map { measurer.measure(if (hidden) "•••" else compact(it), small) } }
    val from = remember(start, small) { measurer.measure(start, small) }
    val to = remember(end, small) { measurer.measure(end, small) }
    // Where the last drawing left the axis: the finger needs it.
    val left = remember { FloatArray(1) }
    val pick by rememberUpdatedState({ x: Float, width: Int ->
        val i = Area(left[0], 0f, width - left[0] - INSET, 0f, scale, count, slots, chart).indexAt(x)
        if (i != index) {
            haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
            onIndex(i)
        }
    })
    Canvas(
        Modifier.fillMaxWidth().height(190.dp)
            .semantics {
                contentDescription = label
                stateDescription = text
                progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..max(1, count - 1).toFloat(), max(0, count - 2))
                setProgress { onIndex(it.roundToInt().coerceIn(0, count - 1)); true }
            }
            .pointerInput(Unit) { detectTapGestures { pick(it.x, size.width) } }
            // Only sideways: up and down still moves the page.
            .pointerInput(Unit) { detectHorizontalDragGestures(onDragStart = { pick(it.x, size.width) }) { change, _ -> pick(change.position.x, size.width) } },
    ) {
        val lineHeight = from.size.height
        left[0] = marks.maxOf { it.size.width } + 10.dp.toPx()
        val area = Area(left[0], lineHeight / 2f, size.width - left[0] - INSET, size.height - lineHeight * 1.5f - 8.dp.toPx(), scale, count, slots, chart, light)
        scale.marks.forEachIndexed { i, v ->
            val y = area.y(v)
            drawLine(if (v == 0L) p.border else p.rule, Offset(area.left, y), Offset(area.right, y), 1.dp.toPx())
            drawText(marks[i], topLeft = Offset(area.left - 10.dp.toPx() - marks[i].size.width, y - lineHeight / 2f))
        }
        val below = size.height - lineHeight
        drawText(from, topLeft = Offset(area.left, below))
        drawText(to, topLeft = Offset(size.width - to.size.width, below))
        draw(area)
    }
}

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

@Composable
fun Key(name: String, color: Color, bar: Boolean = false, dot: Dot = Dot.Solid) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (finish.chart.kind == ChartKind.Dots) DotMark(Tone(color, dot), 10.dp)
        else if (bar && dot == Dot.Ring && finish.chart.kind == ChartKind.Lit) Box(Modifier.size(10.dp).border(2.dp, color, CircleShape))
        else Box(if (bar) Modifier.size(10.dp).background(color, if (finish.chart.kind == ChartKind.Bars) RoundedCornerShape(2.dp) else CircleShape) else Modifier.size(16.dp, 3.dp).background(color, CircleShape))
        Muted(name)
    }
}
