package io.creies.keel.investments.ui.cdt

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.cards.ui.Fact
import io.creies.keel.core.design.charts.Gauge
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.DeleteAction
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.daysBetween
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.Cdt
import io.creies.keel.investments.domain.CdtStatus
import io.creies.keel.investments.domain.ReceivedInterest
import io.creies.keel.investments.domain.endText
import io.creies.keel.investments.domain.find
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.DELETE
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.WhenEnded
import io.creies.keel.session.screen.rememberAsked
import io.creies.keel.session.screen.screenModel

@Composable
fun CdtScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.investments.portfolio.collectAsState()
    val asked = rememberAsked { session.investments.refreshPortfolio() }
    val model = screenModel { CdtViewModel(tools, investments::forgetReceipt, investments::delete) }
    WhenEnded(model.tasks) { if (it == DELETE) navigator.leave(Place.CdtPage(id)) }
    val (a, c) = portfolio?.find(id) ?: (null to null)
    Header(c?.name.orEmpty(), onBack = navigator::back) {
        if (c != null && c.closing == null) Action(tr("Editar"), Modifier.testTag("edit-cdt"), Look.Quiet) { navigator.open(Place.EditCdt(c.id, c.id, null, now())) }
    }
    if (portfolio == null) return Unseen(asked)
    if (a == null || c == null) return Empty(tr("Ese CDT no existe."))
    val closing = c.closing
    Page(Modifier.fillMaxSize().testTag("cdt-page"), 32.dp) {
        item("head") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
                BigFigure(closing?.amount ?: c.value, a.currency)
                if (closing != null) Text(tr("Recibido el {date}. Ganaste {amount}.", "date" to shortDate(closing.date), "amount" to said(c.earned.net, a.currency)))
                else {
                    Term(c)
                    Text(tr("Vale hoy, ya descontada la retención.") + " " + c.endText())
                }
            }
            Column(Modifier.padding(horizontal = 10.dp)) {
                closing?.renewedInto?.let { next -> Action(tr("Se renovó en otro CDT"), look = Look.Quiet) { navigator.open(Place.CdtPage(next)) } }
                c.renewedFrom?.let { old -> Action(tr("Viene de un CDT anterior"), look = Look.Quiet) { navigator.open(Place.CdtPage(old)) } }
            }
        }
        if (c.pending.isNotEmpty()) item("pending") { Pending(c, a.currency) }
        item("actions") { CdtActions(c, model) }
        item("earned") {
            Column(Modifier.padding(top = 20.dp)) {
                Title(if (closing != null) tr("Lo que fue") else tr("Ganancia"), Modifier.padding(start = Edge, end = Edge, bottom = 10.dp))
                if (closing == null) {
                    Fact(tr("Intereses hasta hoy"), a.currency, c.earned.gross)
                    Fact(tr("Retención del {value}\u00a0%", "value" to formatDecimal(c.terms.withholding)), a.currency, c.earned.net - c.earned.gross)
                    Fact(tr("Llevas ganado"), a.currency, c.earned.net)
                    c.next?.let { Fact(tr("Próximo pago, {date}", "date" to shortDate(it.date)), a.currency, it.interest.net) }
                    Fact(tr("Recibes al vencer"), a.currency, c.atMaturity)
                }
                Fact(tr("Capital"), a.currency, c.terms.principal)
            }
        }
        item("terms") {
            Column(Modifier.padding(start = Edge, end = Edge, top = 28.dp), Arrangement.spacedBy(4.dp)) {
                Title(tr("Condiciones"), Modifier.padding(bottom = 6.dp))
                Text(tr("Tasa del {value}\u00a0% E.A.", "value" to formatDecimal(c.terms.annual)))
                Text(tr("Abierto el {date}, a {count}", "date" to shortDate(c.terms.opened), "count" to pluralize(daysBetween(c.terms.opened, c.terms.maturity), "día")))
                Text(tr("Paga los intereses {value}", "value" to c.terms.payout.label.replaceFirstChar(Char::lowercase)))
                Muted(tr("Año de {dayCount} días", "dayCount" to c.terms.dayCount))
            }
        }
        if (c.received.isNotEmpty()) {
            item("received") { Title(tr("Intereses recibidos"), Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 10.dp)) }
            items(c.received, { it.date }) { Received(c, it, a.currency, model, Modifier.animateItem()) }
        }
    }
}

/** How much of its time has gone by. */
@Composable
private fun Term(c: Cdt) {
    val whole = daysBetween(c.terms.opened, c.terms.maturity)
    val gone = daysBetween(c.terms.opened, today()).coerceIn(0, whole)
    Gauge(if (whole > 0) gone.toFloat() / whole else 1f, palette.chart(palette.inflow), height = 14.dp)
    Muted(tr("Día {gone} de {whole}", "gone" to gone, "whole" to whole))
}

@Composable
private fun Pending(c: Cdt, currency: Currency) {
    val navigator = LocalNavigator.current
    Column(Modifier.padding(top = 16.dp)) {
        Title(tr("Intereses por registrar"), Modifier.padding(start = Edge, end = Edge, bottom = 10.dp))
        c.pending.forEach { p ->
            Column(Modifier.padding(horizontal = Edge)) { Rule() }
            LineRow(icon = { Badge(Pictures.Percent, palette.inflow) }, end = { Amount(p.interest.net, currency, signed = true) }) { Text(shortDate(p.date)) }
            Action(tr("Registrar"), Modifier.padding(start = 60.dp, bottom = 6.dp).testTag("receive-interest"), Look.Quiet) { navigator.open(Place.ReceiveCdt(c.id, p.date, now())) }
        }
    }
}

@Composable
private fun CdtActions(c: Cdt, model: CdtViewModel) {
    val navigator = LocalNavigator.current
    val state by model.state.collectAsState()
    val enabled = state.can(OPEN_AGAIN, DELETE)
    // The order matters: what is pending has a place in the account before the end does.
    val waiting = c.pending.isNotEmpty()
    val closing = c.closing
    Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
        Buttons {
            if (c.status == CdtStatus.Matured) {
                Action(tr("Lo recibí"), Modifier.testTag("close-cdt"), Look.Strong, !waiting) { navigator.open(Place.ReceiveCdt(c.id, null, now())) }
                Action(tr("Lo renové"), Modifier.testTag("renew-cdt"), enabled = !waiting) { navigator.open(Place.EditCdt(newId(), c.id, null, now())) }
            }
            if (c.status == CdtStatus.Active) Action(tr("Terminó antes"), Modifier.testTag("close-cdt"), enabled = !waiting) { navigator.open(Place.ReceiveCdt(c.id, null, now())) }
            if (closing != null && closing.renewedInto == null) Action(tr("Deshacer el cierre"), enabled = enabled) { model.openAgain(c) }
            if (closing?.renewedInto == null) DeleteAction(c.name, enabled) { model.delete(c) }
        }
        if (waiting && closing == null) Muted(tr("Registra primero los intereses pendientes."))
        if (!state.isOnline) Muted(tr("Para cambiarlo necesitas conexión con Keel."))
    }
}

@Composable
private fun Received(c: Cdt, r: ReceivedInterest, currency: Currency, model: CdtViewModel, modifier: Modifier) {
    val state by model.state.collectAsState()
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(icon = { Badge(Icons.Check, palette.muted) }, end = { Amount(r.amount, currency) }) { Text(shortDate(r.receivedOn)) }
        if (c.closing == null) Action(tr("Quitar"), Modifier.padding(start = 60.dp, bottom = 6.dp), Look.Quiet, state.can(r.date)) { model.forget(c, r.date) }
    }
}
