package io.creies.keel.panel.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.ui.MarkBadge
import io.creies.keel.categories.ui.marksOf
import io.creies.keel.core.design.charts.dots
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.effects.chartLight
import io.creies.keel.core.design.effects.glowRect
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.groove
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.format
import io.creies.keel.core.language.tr
import io.creies.keel.panel.domain.Breakdown
import io.creies.keel.panel.domain.Part
import io.creies.keel.panel.domain.Period
import io.creies.keel.panel.domain.percentText
import io.creies.keel.session.LocalSession
import kotlin.math.max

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
                Segment(listOf(true to tr("Torta"), false to tr("Barras")), pie, session.device::setPie, if (title != null) Modifier.widthIn(max = 180.dp) else Modifier)
            }
            val key = "$period $currency"
            if (pie) Pie(b, currency, categories, key, onOpen) else Bars(b, currency, categories, key, onOpen)
        } else if (b.refunds.isEmpty()) {
            Muted(tr("Sin gastos en estas fechas."), Modifier.padding(horizontal = Edge))
        }
        if (b.refunds.isNotEmpty()) {
            Muted(tr("Con más devoluciones que gastos. No entran en los porcentajes."), Modifier.padding(start = Edge, end = Edge, top = 16.dp))
            b.refunds.forEach { r -> LineRow(onClick = { onOpen(r) }, end = { Amount(r.total, currency) }) { Text(r.name) } }
        }
    }
}

@Composable
internal fun Figures(total: Long, percent: Int, currency: Currency) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Muted(percentText(percent))
        Amount(total, currency)
    }
}

@Composable
internal fun Name(part: Part, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(part.name, Modifier.weight(1f, fill = false), maxLines = 2)
        if (part.opens) Icon(Pictures.Next, tr("Ver subcategorías"), Modifier.padding(start = 4.dp).size(18.dp), palette.muted)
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
                        Muted(tr("antes, {amount}", "amount" to if (hidden) "•••••" else format(part.previous, currency)))
                    }
                }
            }
        }
        if (b.parts.size > SHOWN) {
            Action(if (all) tr("Ver menos") else tr("Ver las {length} categorías", "length" to b.parts.size), Modifier.padding(start = 10.dp), Look.Quiet) { all = !all }
        }
    }
}

/** A slice this thin has no room for its percentage. */
