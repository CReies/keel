package io.creies.keel.cards.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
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
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.cards.domain.Bill
import io.creies.keel.cards.domain.Breakdown
import io.creies.keel.cards.domain.CardCutoff
import io.creies.keel.cards.domain.CardProgress
import io.creies.keel.cards.domain.CardSummary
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
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Block
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.groove
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.relativeDay
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.shortMonth
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.installments.domain.inInstallments
import io.creies.keel.installments.ui.PurchaseRow
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.schedules.domain.changeOf
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.TransactionKind

@Composable
fun CardScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val cards by session.agenda.cards.collectAsState()
    val views by session.agenda.views.collectAsState()
    val card = cards?.find { it.accountId == id }
    val view = views[id]
    fun configure() = navigator.open(Place.Configure(id, SystemClock.elapsedRealtime()))
    Header(card?.name.orEmpty(), onBack = navigator::back) {
        if (view?.settings != null) Action("Configurar", Modifier.testTag("configure"), Look.Quiet) { configure() }
    }
    if (card == null) return if (cards == null) Loading() else Empty("Esa tarjeta no existe.")
    val status = card.status
    if (status == null) {
        Column(Modifier.padding(horizontal = Edge, vertical = 12.dp), Arrangement.spacedBy(16.dp)) {
            Text("Debes ${said(card.debt, card.currency)}. Escribe el cupo, el corte y el pago para calcular cada mínimo, o importa un extracto de la tarjeta.")
            Buttons {
                Action("Configurar tarjeta", Modifier.testTag("configure"), Look.Strong) { configure() }
                Action("Movimientos") { navigator.open(Place.Movements(Filter(account = id))) }
                Manage(card)
            }
        }
        return
    }
    val detail = view?.detail
    var all by rememberSaveable { mutableStateOf(false) }
    Page(Modifier.fillMaxSize().testTag("card-page"), 32.dp) {
        item("limit") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
                Muted("Cupo disponible${if (status.last4.isEmpty()) "" else ", termina en ${status.last4}"}")
                BigFigure(status.available, card.currency)
                LimitBar(listOf(card))
                LimitFoot(status.limit, status.available, card.currency)
                missingText(status.missingRates)?.let {
                    Muted(it)
                    Action("Agregar la tasa", onClick = ::configure)
                }
            }
        }
        item("pay") { Pay(card, Modifier.padding(top = 20.dp)) }
        if (detail == null) {
            item("loading") { Loading() }
            return@Page
        }
        val (long, single) = detail.purchases.partition { it.inInstallments }
        if (long.isNotEmpty()) {
            item("installments") { Title("Compras a cuotas", Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 12.dp)) }
            items(long, { it.transactionId }) { PurchaseRow(it, card.currency, Modifier.animateItem()) }
        }
        item("cutoffs") { Cutoffs(id, detail, card.currency, Modifier.padding(top = 28.dp)) }
        if (card.debt > 0) item("simulator") { Simulator(id, card.currency, detail, status.minimumPending, card.debt, Modifier.padding(top = 28.dp)) }
        item("purchases") {
            Column(Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 6.dp), Arrangement.spacedBy(4.dp)) {
                Title(if (long.isEmpty()) "Compras por pagar" else "Compras a 1 cuota por pagar")
                if (single.isEmpty()) Muted(if (long.isEmpty()) "No debes ninguna compra." else "No debes ninguna compra a 1 cuota.")
            }
        }
        items(if (all) single else single.take(SHOWN), { it.transactionId }) { Purchase(it, card.currency, Modifier.animateItem()) }
        if (single.size > SHOWN) {
            item("more") { Action(if (all) "Ver menos" else "Ver las ${single.size} compras", Modifier.padding(start = 10.dp), Look.Quiet) { all = !all } }
        }
    }
}

private const val SHOWN = 8

/** What is due now, with the payments still to be sent already taken off: nobody pays twice. */
@Composable
private fun Pay(card: CardSummary, modifier: Modifier) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val queued by session.outbox.list.collectAsState()
    val waiting = remember(queued, card) { changeOf(card.accountId, queued, today()).paid }
    val s = card.status ?: return
    Sheet(modifier.testTag("pay"), 3) {
        if (s.minimumPending > 0) {
            val due = s.due
            val until = due?.let { "${if (s.overdue) "Venció el" else "Hasta el"} ${shortDate(it)}, ${relativeDay(it)}" }.orEmpty()
            Muted("Falta pagar del mínimo")
            Amount(rolling(s.minimumPending), card.currency, style = MaterialTheme.typography.headlineSmall)
            if (s.overdue) Problem(until) else Muted(until)
        } else {
            Text("El mínimo está pagado.", color = palette.inflow, fontWeight = Strong)
            Muted("Próximo corte: ${shortDate(s.nextCutoff)}, ${relativeDay(s.nextCutoff)}")
        }
        if (waiting > 0) Muted("Ya está descontado tu pago de ${said(waiting, card.currency)}, que se envía cuando haya conexión.", Modifier.testTag("waiting-payment"))
        Buttons {
            if (card.debt > 0) {
                Action("Registrar un pago", Modifier.testTag("pay-card"), if (s.minimumPending > 0) Look.Strong else Look.Plain) {
                    val amount = s.minimumPending.takeIf { it > 0 } ?: card.debt
                    val form = Form(kind = TransactionKind.Transfer, amount = toInput(amount), target = card.accountId, description = "Pago ${card.name}")
                    navigator.open(Place.Record(form, SystemClock.elapsedRealtime()))
                }
            }
            Action("Movimientos") { navigator.open(Place.Movements(Filter(account = card.accountId))) }
            Manage(card)
        }
    }
}

/** What any account can do. */
@Composable
private fun Manage(card: CardSummary) {
    val navigator = LocalNavigator.current
    Action("Cuadrar", look = Look.Quiet) { navigator.open(Place.Reconcile(card.accountId)) }
    Action("Editar cuenta", look = Look.Quiet) { navigator.open(Place.EditAccount(card.accountId, isNew = false, AccountKind.Card, now())) }
}

/** What each cutoff charged and what the next ones will. The one being read is chosen in the chart or with the arrows. */
@Composable
private fun Cutoffs(id: String, detail: CardProgress, currency: Currency, modifier: Modifier) {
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
            Title("Cortes")
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Key("Cerrados", p.border, bar = true)
                Key("En curso", p.chart(), bar = true)
                if (detail.later.isNotEmpty()) Key("Por venir", p.chart().copy(alpha = 0.4f), bar = true)
            }
        }
        if (cuts.size > 1 && cuts.any { it.minimum != 0L }) {
            Column(Modifier.padding(horizontal = Edge)) {
                Plot(
                    scale, cuts.size, index, { chosen = cuts[it].cutoff }, "Mínimo de cada corte", "${shortDate(cut.cutoff)}: ${said(cut.minimum, currency)}",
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
            IconAction(Pictures.Previous, "Corte anterior", enabled = index > 0) { go(index - 1) }
            Column(Modifier.weight(1f).testTag("cutoff"), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (cut.next != null) "Próximo corte" else if (cut.later != null) "Corte por venir" else if (index == last) "Último corte" else "Corte anterior", fontWeight = Strong)
                Muted(shortDate(cut.cutoff))
            }
            IconAction(Pictures.Next, "Corte siguiente", enabled = index < cuts.lastIndex) { go(index + 1) }
        }
        AnimatedContent(cut, Modifier.animateContentSize(), contentKey = { it.cutoff }, label = "cutoff") { c ->
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                val closed = c.closed
                val next = c.next
                val later = c.later
                when {
                    closed != null -> Closed(id, closed, currency)
                    next != null -> {
                        Muted("Con lo comprado hasta hoy y si pagas el mínimo a tiempo.", Modifier.padding(horizontal = Edge))
                        Figures(next.minimum, next.total, next.due, currency)
                        Items(next.breakdown, currency)
                    }
                    later != null -> {
                        Fact("Pago mínimo", currency, later.minimum)
                        if (later.interest > 0) Fact("De ellos, intereses", currency, later.interest)
                    }
                }
            }
        }
        detail.later.lastOrNull()?.let { Muted("Con lo comprado hasta hoy, el último cobro es el ${shortDate(it.cutoff)}.", Modifier.padding(horizontal = Edge)) }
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
            Muted("Mínimo")
            Amount(minimum, currency, style = style)
        }
        Column(Modifier.weight(1f)) {
            Muted("Total")
            Amount(total, currency, style = style)
        }
        Column(Modifier.weight(1f)) {
            Muted("Vence")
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
    Muted(if (real != null) "Valores del extracto." else "Calculado por Keel.", Modifier.padding(horizontal = Edge))
    Figures(real?.minimum ?: bill.minimum, real?.total ?: bill.total, real?.due ?: bill.due, currency)
    real?.alternative?.let { Muted("Con ${said(it, currency)} evitas la mora, según el banco.", Modifier.padding(horizontal = Edge)) }
    if (real == null) {
        Items(bill.breakdown, currency)
        missingText(bill.missingRates)?.let { Muted(it, Modifier.padding(horizontal = Edge)) }
    } else {
        Action(if (comparing) "Ocultar lo calculado" else "Comparar con lo calculado", Modifier.padding(start = 10.dp), Look.Quiet) { comparing = !comparing }
        if (comparing) Difference(bill, real, currency)
    }
    if (c.unrecorded > 0) {
        Action("Registrar ${said(c.unrecorded, currency)} de intereses y cargos", Modifier.padding(horizontal = Edge).testTag("record-costs"), enabled = !busy && connection.online) {
            busy = true
            session.writer.act(done = { why ->
                busy = false
                if (why == null) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            }) {
                session.agenda.saw(session.client.cards.recordCosts(id, bill.cutoff))
                session.notices.say("Intereses y cargos registrados")
            }
        }
    }
    if (real?.imported != true) Action("${if (real != null) "Corregir" else "Escribir"} los valores del extracto", Modifier.padding(start = 10.dp).testTag("type-statement"), Look.Quiet) {
        navigator.open(Place.Statement(id, bill.cutoff, now()))
    }
}

@Composable
private fun Difference(bill: Bill, real: RealStatement, currency: Currency) {
    val rows = listOf(
        Triple("Mínimo", real.minimum, bill.minimum),
        Triple("Total", real.total, bill.total),
        Triple("Intereses", real.interest + real.lateInterest, bill.breakdown.interest + bill.breakdown.lateInterest),
    )
    val margin = Modifier.padding(horizontal = Edge)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (rows.all { it.second == it.third }) Text("Lo calculado coincide con el extracto.", margin, color = palette.inflow)
        else {
            Column {
                rows.forEach { (name, bank, keel) ->
                    Column(margin) { Rule() }
                    LineRow(end = { if (bank == keel) Muted("Igual") else Amount(bank - keel, currency, signed = true) }) {
                        Text(name)
                        Muted("Banco ${said(bank, currency)}, Keel ${said(keel, currency)}")
                    }
                }
            }
            if (real.followsGap) Muted("Falta el extracto anterior: Keel no conoce todas las compras que siguen en cuotas.", margin)
            missingText(bill.missingRates)?.let { Muted(it, margin) }
            Muted("Desde este corte se sigue con los valores del banco.", margin)
        }
        Text("Desglose calculado", margin, fontWeight = Strong)
        Items(bill.breakdown, currency)
    }
}

@Composable
private fun Purchase(m: PendingPurchase, currency: Currency, modifier: Modifier) {
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(end = { Amount(m.pending, currency) }) {
            Text(m.description.ifEmpty { "Compra" }, maxLines = 2)
            Muted(listOfNotNull(shortDate(m.date), m.annualRate?.let(::rateText)).joinToString(", "))
        }
    }
}
