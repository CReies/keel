package io.creies.keel.investments.ui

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
import io.creies.keel.cards.Fact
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
import io.creies.keel.core.format.relativeDay
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.today
import io.creies.keel.investments.domain.Cdt
import io.creies.keel.investments.domain.CdtStatus
import io.creies.keel.investments.domain.ReceivedInterest
import io.creies.keel.investments.domain.find
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.rememberDoing

@Composable
fun CdtScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.investments.portfolio.collectAsState()
    val asked = rememberAsked { session.investments.refreshPortfolio() }
    val (a, c) = portfolio?.find(id) ?: (null to null)
    Header(c?.name.orEmpty(), onBack = navigator::back) {
        if (c != null && c.closing == null) Action("Editar", Modifier.testTag("edit-cdt"), Look.Quiet) { navigator.open(Place.EditCdt(c.id, c.id, null, now())) }
    }
    if (portfolio == null) return Unseen(asked)
    if (a == null || c == null) return Empty("Ese CDT no existe.")
    val closing = c.closing
    Page(Modifier.fillMaxSize().testTag("cdt-page"), 32.dp) {
        item("head") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
                BigFigure(closing?.amount ?: c.value, a.currency)
                if (closing != null) Text("Recibido el ${shortDate(closing.date)}. Ganaste ${said(c.earned.net, a.currency)}.")
                else {
                    Term(c)
                    Text("Vale hoy, ya descontada la retención. ${if (c.status == CdtStatus.Matured) "Venció" else "Vence"} el ${shortDate(c.terms.maturity)}, ${relativeDay(c.terms.maturity)}.")
                }
            }
            Column(Modifier.padding(horizontal = 10.dp)) {
                closing?.renewedInto?.let { next -> Action("Se renovó en otro CDT", look = Look.Quiet) { navigator.open(Place.CdtPage(next)) } }
                c.renewedFrom?.let { old -> Action("Viene de un CDT anterior", look = Look.Quiet) { navigator.open(Place.CdtPage(old)) } }
            }
        }
        if (c.pending.isNotEmpty()) item("pending") { Pending(c, a.currency) }
        item("actions") { CdtActions(c) }
        item("earned") {
            Column(Modifier.padding(top = 20.dp)) {
                Title(if (closing != null) "Lo que fue" else "Ganancia", Modifier.padding(start = Edge, end = Edge, bottom = 10.dp))
                if (closing == null) {
                    Fact("Intereses hasta hoy", a.currency, c.earned.gross)
                    Fact("Retención del ${formatDecimal(c.terms.withholding)}\u00a0%", a.currency, c.earned.net - c.earned.gross)
                    Fact("Llevas ganado", a.currency, c.earned.net)
                    c.next?.let { Fact("Próximo pago, ${shortDate(it.date)}", a.currency, it.interest.net) }
                    Fact("Recibes al vencer", a.currency, c.atMaturity)
                }
                Fact("Capital", a.currency, c.terms.principal)
            }
        }
        item("terms") {
            Column(Modifier.padding(start = Edge, end = Edge, top = 28.dp), Arrangement.spacedBy(4.dp)) {
                Title("Condiciones", Modifier.padding(bottom = 6.dp))
                Text("Tasa del ${formatDecimal(c.terms.annual)}\u00a0% E.A.")
                Text("Abierto el ${shortDate(c.terms.opened)}, a ${pluralize(daysBetween(c.terms.opened, c.terms.maturity), "día")}")
                Text("Paga los intereses ${c.terms.payout.label.replaceFirstChar(Char::lowercase)}")
                Muted("Año de ${c.terms.dayCount} días")
            }
        }
        if (c.received.isNotEmpty()) {
            item("received") { Title("Intereses recibidos", Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 10.dp)) }
            items(c.received, { it.date }) { Received(c, it, a.currency, Modifier.animateItem()) }
        }
    }
}

/** How much of its time has gone by. */
@Composable
private fun Term(c: Cdt) {
    val whole = daysBetween(c.terms.opened, c.terms.maturity)
    val gone = daysBetween(c.terms.opened, today()).coerceIn(0, whole)
    Gauge(if (whole > 0) gone.toFloat() / whole else 1f, palette.chart(palette.inflow), height = 14.dp)
    Muted("Día $gone de $whole")
}

@Composable
private fun Pending(c: Cdt, currency: Currency) {
    val navigator = LocalNavigator.current
    Column(Modifier.padding(top = 16.dp)) {
        Title("Intereses por registrar", Modifier.padding(start = Edge, end = Edge, bottom = 10.dp))
        c.pending.forEach { p ->
            Column(Modifier.padding(horizontal = Edge)) { Rule() }
            LineRow(icon = { Badge(Pictures.Percent, palette.inflow) }, end = { Amount(p.interest.net, currency, signed = true) }) { Text(shortDate(p.date)) }
            Action("Registrar", Modifier.padding(start = 60.dp, bottom = 6.dp).testTag("receive-interest"), Look.Quiet) { navigator.open(Place.ReceiveCdt(c.id, p.date, now())) }
        }
    }
}

@Composable
private fun CdtActions(c: Cdt) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    val enabled = !doing.busy && connection.online
    // The order matters: what is pending has a place in the account before the end does.
    val waiting = c.pending.isNotEmpty()
    val closing = c.closing
    Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
        Buttons {
            if (c.status == CdtStatus.Matured) {
                Action("Lo recibí", Modifier.testTag("close-cdt"), Look.Strong, !waiting) { navigator.open(Place.ReceiveCdt(c.id, null, now())) }
                Action("Lo renové", Modifier.testTag("renew-cdt"), enabled = !waiting) { navigator.open(Place.EditCdt(newId(), c.id, null, now())) }
            }
            if (c.status == CdtStatus.Active) Action("Terminó antes", Modifier.testTag("close-cdt"), enabled = !waiting) { navigator.open(Place.ReceiveCdt(c.id, null, now())) }
            if (closing != null && closing.renewedInto == null) Action("Deshacer el cierre", enabled = enabled) {
                doing.run {
                    session.investments.saw(session.client.investments.forgetReceipt(c.id, null))
                    session.notices.say("Cierre deshecho")
                }
            }
            if (closing?.renewedInto == null) DeleteAction(c.name, enabled) {
                doing.run(then = { navigator.leave(Place.CdtPage(c.id)) }) {
                    session.client.investments.deleteCdt(c)
                    session.investments.forget(c)
                    session.notices.say("${c.name} eliminado")
                }
            }
        }
        if (waiting && closing == null) Muted("Registra primero los intereses pendientes.")
        if (!connection.online) Muted("Para cambiarlo necesitas conexión con Keel.")
    }
}

@Composable
private fun Received(c: Cdt, r: ReceivedInterest, currency: Currency, modifier: Modifier) {
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(icon = { Badge(Icons.Check, palette.muted) }, end = { Amount(r.amount, currency) }) { Text(shortDate(r.receivedOn)) }
        if (c.closing == null) Action("Quitar", Modifier.padding(start = 60.dp, bottom = 6.dp), Look.Quiet, !doing.busy && connection.online) {
            doing.run {
                session.investments.saw(session.client.investments.forgetReceipt(c.id, r.date))
                session.notices.say("Intereses quitados")
            }
        }
    }
}
