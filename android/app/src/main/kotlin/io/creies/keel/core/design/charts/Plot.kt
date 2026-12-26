package io.creies.keel.core.design.charts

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.effects.chartLight
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.ChartStyle
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.compact
import kotlin.math.floor
import kotlin.math.max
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

@Composable
fun Key(name: String, color: Color, bar: Boolean = false, dot: Dot = Dot.Solid) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (finish.chart.kind == ChartKind.Dots) DotMark(Tone(color, dot), 10.dp)
        else if (bar && dot == Dot.Ring && finish.chart.kind == ChartKind.Lit) Box(Modifier.size(10.dp).border(2.dp, color, CircleShape))
        else Box(if (bar) Modifier.size(10.dp).background(color, if (finish.chart.kind == ChartKind.Bars) RoundedCornerShape(2.dp) else CircleShape) else Modifier.size(16.dp, 3.dp).background(color, CircleShape))
        Muted(name)
    }
}
