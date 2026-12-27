package io.creies.keel.panel.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.ui.MarkBadge
import io.creies.keel.categories.ui.marksOf
import io.creies.keel.core.design.charts.DotMark
import io.creies.keel.core.design.charts.Tone
import io.creies.keel.core.design.charts.dots
import io.creies.keel.core.design.charts.mark
import io.creies.keel.core.design.charts.toneOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.effects.chartLight
import io.creies.keel.core.design.effects.glowRect
import io.creies.keel.core.design.effects.glowing
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.groove
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.format
import io.creies.keel.panel.domain.Breakdown
import io.creies.keel.panel.domain.Part
import io.creies.keel.panel.domain.Period
import io.creies.keel.panel.domain.Piece
import io.creies.keel.panel.domain.RING_RADIUS
import io.creies.keel.panel.domain.Slice
import io.creies.keel.panel.domain.dotsOf
import io.creies.keel.panel.domain.percentText
import io.creies.keel.panel.domain.ringOf
import io.creies.keel.panel.domain.slicesOf
import io.creies.keel.panel.domain.spread
import io.creies.keel.session.LocalSession
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private const val SHOWN = 7

/** How much each category weighs in what was spent, as a pie or as bars. Both say the same. */
@Composable
fun CategoryBreakdown(b: Breakdown, currency: Currency, categories: List<Category>, period: Period, title: String?, onOpen: (Part) -> Unit) {
    val session = LocalSession.current
    val pie by session.device.pie.collectAsState()
    Column {
        if (b.parts.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Edge), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                if (title != null) Title(title, Modifier.weight(1f))
                Segment(listOf(true to "Torta", false to "Barras"), pie, session.device::setPie, if (title != null) Modifier.widthIn(max = 180.dp) else Modifier)
            }
            val key = "$period $currency"
            if (pie) Pie(b, currency, categories, key, onOpen) else Bars(b, currency, categories, key, onOpen)
        } else if (b.refunds.isEmpty()) {
            Muted("Sin gastos en estas fechas.", Modifier.padding(horizontal = Edge))
        }
        if (b.refunds.isNotEmpty()) {
            Muted("Con más devoluciones que gastos. No entran en los porcentajes.", Modifier.padding(start = Edge, end = Edge, top = 16.dp))
            b.refunds.forEach { r -> LineRow(onClick = { onOpen(r) }, end = { Amount(r.total, currency) }) { Text(r.name) } }
        }
    }
}

@Composable
private fun Figures(total: Long, percent: Int, currency: Currency) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Muted(percentText(percent))
        Amount(total, currency)
    }
}

@Composable
private fun Name(part: Part, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(part.name, Modifier.weight(1f, fill = false), maxLines = 2)
        if (part.opens) Icon(Pictures.Next, "Ver subcategorías", Modifier.padding(start = 4.dp).size(18.dp), palette.muted)
    }
}

@Composable
private fun Bars(b: Breakdown, currency: Currency, categories: List<Category>, key: String, onOpen: (Part) -> Unit) {
    val p = palette
    val marks = remember(categories) { marksOf(categories) }
    val drawn = rememberDrawing("bars $key", lively = true)
    val track = groove
    val inDots = finish.chart.kind == ChartKind.Dots
    val light = chartLight
    var all by rememberSaveable { mutableStateOf(false) }
    val largest = max(1, b.parts.maxOf { max(it.total, it.previous) })
    Column(Modifier.padding(top = 8.dp)) {
        (if (all) b.parts else b.parts.take(SHOWN)).forEach { part ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(part) }.padding(horizontal = Edge, vertical = 9.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                MarkBadge(marks[part.id])
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Name(part, Modifier.weight(1f))
                        Figures(part.total, part.percent, currency)
                    }
                    val share = part.total.toFloat() / largest
                    if (inDots) Canvas(Modifier.fillMaxWidth().height(6.dp)) { dots(share * drawn(), p.spend, track) }
                    else if (light > 0) Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                        val full = Size(size.width * share * drawn(), size.height)
                        val round = CornerRadius(size.height / 2)
                        drawRoundRect(track, cornerRadius = round)
                        glowRect(p.spend, Offset.Zero, full, round.x, light)
                        drawRoundRect(p.spend, size = full, cornerRadius = round)
                    }
                    else Box(
                        Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(track)
                            .drawBehind { drawRoundRect(p.spend, size = Size(size.width * share * drawn(), size.height), cornerRadius = CornerRadius(size.height / 2)) },
                    )
                    if (part.previous > 0) {
                        val hidden = LocalHidden.current
                        Muted("antes ${if (hidden) "•••••" else format(part.previous, currency)}")
                    }
                }
            }
        }
        if (b.parts.size > SHOWN) {
            Action(if (all) "Ver menos" else "Ver las ${b.parts.size} categorías", Modifier.padding(start = 10.dp), Look.Quiet) { all = !all }
        }
    }
}

/** A slice this thin has no room for its percentage. */
private const val LABELED = 7

@Composable
private fun Pie(b: Breakdown, currency: Currency, categories: List<Category>, key: String, onOpen: (Part) -> Unit) {
    val p = palette
    val kind = finish.chart.kind
    val slices = remember(b, kind) { slicesOf(b).let { if (kind == ChartKind.Bars || kind == ChartKind.Dots) it else it.spread() } }
    val light = chartLight
    val marks = remember(categories) { marksOf(categories) }
    val drawn = rememberDrawing("pie $key")
    var chosen by rememberSaveable(key) { mutableStateOf<String?>(null) }
    var open by rememberSaveable(key) { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val measurer = rememberTextMeasurer()
    val figure = MaterialTheme.typography.titleMedium
    val large = MaterialTheme.typography.headlineSmall
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // The list below has everything the drawing says.
        val alphas = slices.map { s -> animateFloatAsState(if (chosen == null || chosen == s.key) 1f else 0.35f, tween(finish.time(150)), label = s.key) }
        Canvas(
            Modifier.padding(horizontal = Edge, vertical = 16.dp).widthIn(max = 280.dp).fillMaxWidth().aspectRatio(1f).testTag("pie")
                .pointerInput(slices) {
                    detectTapGestures { at ->
                        val x = at.x - size.width / 2f
                        val y = at.y - size.height / 2f
                        val turn = ((atan2(x, -y) / (2 * PI) + 1) % 1).toFloat()
                        val touched = if (hypot(x, y) > size.width / 2f) null else slices.firstOrNull { turn < it.to }?.key
                        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        chosen = touched.takeIf { it != chosen }
                    }
                },
        ) {
            val progress = drawn()
            if (kind != ChartKind.Bars) {
                if (kind == ChartKind.Round) slices.forEachIndexed { i, s -> piece(ringOf(s, slices.size == 1), p.toneOf(s.hue).color, progress, alphas[i].value) }
                else if (kind == ChartKind.Lit) slices.forEachIndexed { i, s ->
                    val color = p.toneOf(s.hue).color
                    glowing(light) { wider, alpha -> arc(s, color, progress, alpha * alphas[i].value, 0.83f, 0.08f * wider * 0.8f, slices.size == 1) }
                    arc(s, color, progress, alphas[i].value, 0.83f, 0.08f, slices.size == 1)
                }
                else if (kind == ChartKind.Glass) slices.forEachIndexed { i, s ->
                    val color = p.toneOf(s.hue).color
                    arc(s, color, progress, alphas[i].value * 0.5f, 0.78f, 0.3f, slices.size == 1)
                    arc(s, color, progress, alphas[i].value, 0.955f, 0.05f, slices.size == 1)
                }
                else rings(slices, progress) { i -> p.toneOf(slices[i].hue) to alphas[i].value }
                // What is thin has no room for its percentage.
                slices.firstOrNull { it.key == chosen }?.let { s ->
                    val text = measurer.measure(percentText(s.percent), large)
                    drawText(text, p.ink, Offset(center.x - text.size.width / 2f, center.y - text.size.height / 2f))
                }
                return@Canvas
            }
            val gap = 2.dp.toPx()
            slices.forEachIndexed { i, s ->
                val color = s.hue?.let(p.hues::get) ?: p.border
                val sweep = (s.to - s.from) * 360 * progress
                drawArc(color, s.from * 360 * progress - 90, sweep, useCenter = true, alpha = alphas[i].value)
                if (slices.size > 1) drawArc(p.paper, s.from * 360 * progress - 90, sweep, useCenter = true, style = Stroke(gap))
            }
            if (slices.size > 1 && progress > 0.8f) {
                slices.filter { it.percent >= LABELED }.forEach { s ->
                    val middle = (s.from + s.to) * PI
                    val text = measurer.measure(percentText(s.percent), figure)
                    val reach = size.minDimension / 2 * 0.68f
                    drawText(
                        text, if (s.hue == null) p.paper else p.onHue,
                        Offset(center.x + (sin(middle) * reach).toFloat() - text.size.width / 2f, center.y - (cos(middle) * reach).toFloat() - text.size.height / 2f),
                        alpha = min(1f, (progress - 0.8f) * 5),
                    )
                }
            }
        }
        slices.forEach { s ->
            val on = chosen == s.key
            val color = s.hue?.let(p.hues::get) ?: p.border
            val only = s.parts.first()
            Row(
                Modifier.fillMaxWidth().background(if (on) p.track else Color.Transparent)
                    .clickable { if (s.hue == null) open = !open else onOpen(only) }
                    .heightIn(min = 54.dp).padding(horizontal = Edge, vertical = 6.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                if (kind == ChartKind.Dots) Box(Modifier.size(34.dp), Alignment.Center) { DotMark(p.toneOf(s.hue), 14.dp) }
                else Badge(if (s.hue == null) Pictures.Entries else marks[only.id]?.icon ?: Pictures.Tag, color, solid = true, size = 34.dp)
                if (s.hue != null) Name(only, Modifier.weight(1f))
                else Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(s.name)
                    Icon(Icons.Down, if (open) "Ocultar" else "Ver cuáles", Modifier.padding(start = 4.dp).size(20.dp), p.muted)
                }
                Figures(s.total, s.percent, currency)
            }
            if (s.hue == null) {
                AnimatedVisibility(open) {
                    Column(Modifier.padding(start = 26.dp)) {
                        s.parts.forEach { part ->
                            Row(
                                Modifier.fillMaxWidth().clickable { onOpen(part) }.heightIn(min = 48.dp).padding(horizontal = Edge, vertical = 6.dp),
                                Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                            ) {
                                Name(part, Modifier.weight(1f))
                                Figures(part.total, part.percent, currency)
                            }
                        }
                    }
                }
            }
        }
        val picked = slices.firstOrNull { it.key == chosen }
        if (picked != null && picked.previous > 0) {
            val was = if (LocalHidden.current) "•••••" else format(picked.previous, currency)
            Text("${picked.name}: antes, $was.", Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 10.dp), fontWeight = Strong)
        }
    }
}

/** Each slice is a piece with round ends, apart from the others. */
private fun DrawScope.piece(piece: Piece, color: Color, progress: Float, alpha: Float) {
    val radius = size.minDimension / 2 * RING_RADIUS
    val around = Size(radius * 2, radius * 2)
    val stroke = Stroke(size.minDimension / 2 * piece.width, cap = StrokeCap.Round)
    drawArc(color, piece.from * 360 * progress - 90, (piece.to - piece.from) * 360 * progress, false, Offset(center.x - radius, center.y - radius), around, alpha, stroke)
}

/** A slice as a piece of a ring, cut straight. */
private fun DrawScope.arc(s: Slice, color: Color, progress: Float, alpha: Float, at: Float, width: Float, alone: Boolean) {
    val radius = size.minDimension / 2 * at
    val gap = if (alone) 0f else ARC_GAP / (2 * PI * at).toFloat()
    val from = s.from + gap / 2
    val share = max(0.002f, s.to - s.from - gap)
    drawArc(color, from * 360 * progress - 90, share * 360 * progress, false, Offset(center.x - radius, center.y - radius), Size(radius * 2, radius * 2), alpha, Stroke(size.minDimension / 2 * width))
}
private const val ARC_GAP = 0.045f

/** Three rings of dots. */
private fun DrawScope.rings(slices: List<Slice>, progress: Float, toneOf: (Int) -> Pair<Tone, Float>) {
    val half = size.minDimension / 2
    val owners = dotsOf(slices)
    owners.take((owners.size * progress).toInt()).forEachIndexed { i, owner ->
        val turn = (i + 0.5) / owners.size * 2 * PI
        val (tone, alpha) = toneOf(owner)
        for (r in listOf(0.95f, 0.81f, 0.67f)) mark(Offset(center.x + (sin(turn) * half * r).toFloat(), center.y - (cos(turn) * half * r).toFloat()), half * 0.04f, tone.color, tone.dot, alpha)
    }
}
