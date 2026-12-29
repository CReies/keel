package io.creies.keel.cards.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.cards.domain.Bill
import io.creies.keel.cards.domain.Breakdown
import io.creies.keel.cards.domain.CardCutoff
import io.creies.keel.cards.domain.CardProgress
import io.creies.keel.cards.domain.PendingPurchase
import io.creies.keel.cards.domain.RealStatement
import io.creies.keel.cards.domain.breakdownLines
import io.creies.keel.cards.domain.cutsOf
import io.creies.keel.cards.domain.missingText
import io.creies.keel.cards.domain.rateText
import io.creies.keel.core.design.charts.Key
import io.creies.keel.core.design.charts.Plot
import io.creies.keel.core.design.charts.bar
import io.creies.keel.core.design.charts.scaleOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Block
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.groove
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.shortMonth
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession

@Composable
internal fun Cutoffs(id: String, detail: CardProgress, currency: Currency, modifier: Modifier) {
    val p = palette
    val haptic = LocalHapticFeedback.current
    val cuts = remember(detail) { cutsOf(detail) }
    val last = cuts.indexOfFirst { it.next != null }.let { if (it > 0) it - 1 else it }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val index = cuts.indexOfFirst { it.cutoff == chosen }.takeIf { it >= 0 } ?: last
    val cut = cuts[index]
    val scale = remember(cuts) { scaleOf(cuts.map { it.minimum }) }
    val drawn = rememberDrawing("cutoffs", lively = true)
    fun go(i: Int) {
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        chosen = cuts[i].cutoff
    }
    val slot = if (finish.cards == Cards.Soft || finish.cards == Cards.Glass) groove else p.track
    Block(0, modifier, 12.dp) {
        Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(4.dp)) {
            Title(tr("Cortes"))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Key(tr("Cerrados"), p.border, bar = true)
                Key(tr("En curso"), p.chart(), bar = true)
                if (detail.later.isNotEmpty()) Key(tr("Por venir"), p.chart().copy(alpha = 0.4f), bar = true)
            }
        }
        if (cuts.size > 1 && cuts.any { it.minimum != 0L }) {
            Column(Modifier.padding(horizontal = Edge)) {
                Plot(
                    scale, cuts.size, index, { chosen = cuts[it].cutoff }, tr("Mínimo de cada corte"), "${shortDate(cut.cutoff)}: ${said(cut.minimum, currency)}",
                    shortMonth(cuts.first().cutoff), shortMonth(cuts.last().cutoff), slots = true,
                ) { a ->
                    drawRect(slot, Offset(a.x(index) - a.slot / 2, a.top), Size(a.slot, a.height), alpha = 0.7f)
                    cuts.forEachIndexed { i, c ->
                        bar(a, i, c.minimum, 0, if (c.closed != null) p.border else if (c.next != null) p.chart() else p.chart().copy(alpha = 0.4f), drawn())
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Pictures.Previous, tr("Corte anterior"), enabled = index > 0) { go(index - 1) }
            Column(Modifier.weight(1f).testTag("cutoff"), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (cut.next != null) tr("Próximo corte") else if (cut.later != null) tr("Corte por venir") else if (index == last) tr("Último corte") else tr("Corte anterior"), fontWeight = Strong)
                Muted(shortDate(cut.cutoff))
            }
            IconAction(Pictures.Next, tr("Corte siguiente"), enabled = index < cuts.lastIndex) { go(index + 1) }
        }
        AnimatedContent(cut, Modifier.animateContentSize(), contentKey = { it.cutoff }, label = "cutoff") { c ->
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                val closed = c.closed
                val next = c.next
                val later = c.later
                when {
                    closed != null -> Closed(id, closed, currency)
                    next != null -> {
                        Muted(tr("Con lo comprado hasta hoy y si pagas el mínimo a tiempo."), Modifier.padding(horizontal = Edge))
                        Figures(next.minimum, next.total, next.due, currency)
                        Items(next.breakdown, currency)
                    }
                    later != null -> {
                        Fact(tr("Pago mínimo"), currency, later.minimum)
                        if (later.interest > 0) Fact(tr("De ellos, intereses"), currency, later.interest)
                    }
                }
            }
        }
        detail.later.lastOrNull()?.let { Muted(tr("Con lo comprado hasta hoy, el último cobro es el {date}.", "date" to shortDate(it.cutoff)), Modifier.padding(horizontal = Edge)) }
    }
}

@Composable
fun Fact(name: String, currency: Currency, cents: Long, signed: Boolean = false) {
    Column {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 9.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f))
            Amount(cents, currency, signed = signed)
        }
    }
}

@Composable
private fun Items(b: Breakdown, currency: Currency) = Column { breakdownLines(b).forEach { (name, cents) -> Fact(name, currency, cents) } }

@Composable
private fun Figures(minimum: Long, total: Long, due: String, currency: Currency) {
    val style = MaterialTheme.typography.titleMedium
    Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 4.dp), Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Muted(tr("Mínimo"))
            Amount(minimum, currency, style = style)
        }
        Column(Modifier.weight(1f)) {
            Muted(tr("Total"))
            Amount(total, currency, style = style)
        }
        Column(Modifier.weight(1f)) {
            Muted(tr("Vence"))
            Text(shortDate(due), style = style, maxLines = 1)
        }
    }
}

/** The bank's figures rule when known. Keel's stay next to them with the difference. */
@Composable
private fun Closed(id: String, c: CardCutoff, currency: Currency) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val haptic = LocalHapticFeedback.current
    val connection by session.connection.state.collectAsState()
    var comparing by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val (bill, real) = c
    Muted(if (real != null) tr("Valores del extracto.") else tr("Calculado por Keel."), Modifier.padding(horizontal = Edge))
    Figures(real?.minimum ?: bill.minimum, real?.total ?: bill.total, real?.due ?: bill.due, currency)
    real?.alternative?.let { Muted(tr("Con {amount} evitas la mora, según el banco.", "amount" to said(it, currency)), Modifier.padding(horizontal = Edge)) }
    if (real == null) {
        Items(bill.breakdown, currency)
        missingText(bill.missingRates)?.let { Muted(it, Modifier.padding(horizontal = Edge)) }
    } else {
        Action(if (comparing) tr("Ocultar lo calculado") else tr("Comparar con lo calculado"), Modifier.padding(start = 10.dp), Look.Quiet) { comparing = !comparing }
        if (comparing) Difference(bill, real, currency)
    }
    if (c.unrecorded > 0) {
        Action(tr("Registrar {amount} de intereses y cargos", "amount" to said(c.unrecorded, currency)), Modifier.padding(horizontal = Edge).testTag("record-costs"), enabled = !busy && connection.online) {
            busy = true
            session.writer.act(done = { why ->
                busy = false
                if (why == null) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            }) {
                session.agenda.recordCosts(id, bill.cutoff)
                session.notices.say(tr("Intereses y cargos registrados"))
            }
        }
    }
    if (real?.imported != true) Action(if (real != null) tr("Corregir los valores del extracto") else tr("Escribir los valores del extracto"), Modifier.padding(start = 10.dp).testTag("type-statement"), Look.Quiet) {
        navigator.open(Place.Statement(id, bill.cutoff, now()))
    }
}

@Composable
private fun Difference(bill: Bill, real: RealStatement, currency: Currency) {
    val rows = listOf(
        Triple(tr("Mínimo"), real.minimum, bill.minimum),
        Triple(tr("Total"), real.total, bill.total),
        Triple(tr("Intereses"), real.interest + real.lateInterest, bill.breakdown.interest + bill.breakdown.lateInterest),
    )
    val margin = Modifier.padding(horizontal = Edge)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (rows.all { it.second == it.third }) Text(tr("Lo calculado coincide con el extracto."), margin, color = palette.inflow)
        else {
            Column {
                rows.forEach { (name, bank, keel) ->
                    Column(margin) { Rule() }
                    LineRow(end = { if (bank == keel) Muted(tr("Igual")) else Amount(bank - keel, currency, signed = true) }) {
                        Text(name)
                        Muted(tr("Banco {amount}, Keel {amount2}", "amount" to said(bank, currency), "amount2" to said(keel, currency)))
                    }
                }
            }
            if (real.followsGap) Muted(tr("Falta el extracto anterior: Keel no conoce todas las compras que siguen en cuotas."), margin)
            missingText(bill.missingRates)?.let { Muted(it, margin) }
            Muted(tr("Desde este corte se sigue con los valores del banco."), margin)
        }
        Text(tr("Desglose calculado"), margin, fontWeight = Strong)
        Items(bill.breakdown, currency)
    }
}

@Composable
internal fun Purchase(m: PendingPurchase, currency: Currency, modifier: Modifier) {
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(end = { Amount(m.pending, currency) }) {
            Text(m.description.ifEmpty { tr("Compra") }, maxLines = 2)
            Muted(listOfNotNull(shortDate(m.date), m.annualRate?.let(::rateText)).joinToString(", "))
        }
    }
}
