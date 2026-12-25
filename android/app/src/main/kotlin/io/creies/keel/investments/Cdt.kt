package io.creies.keel.investments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.cashAccounts
import io.creies.keel.api.Cdt
import io.creies.keel.api.CdtReceipt
import io.creies.keel.api.CdtStatus
import io.creies.keel.api.Funding
import io.creies.keel.api.InvestmentAccount
import io.creies.keel.api.Payout
import io.creies.keel.api.Portfolio
import io.creies.keel.api.ReceivedInterest
import io.creies.keel.cards.Fact
import io.creies.keel.core.design.charts.Gauge
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Chip
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.DeleteAction
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.daysBetween
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.relativeDay
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.rememberDoing
import io.creies.keel.session.rememberSaving
import io.creies.keel.transactions.Buttons

private fun Portfolio.find(cdt: String): Pair<InvestmentAccount, Cdt>? =
    accounts.firstNotNullOfOrNull { a -> a.cdts.find { it.id == cdt }?.let { a to it } }

@Composable
fun CdtScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.plans.portfolio.collectAsState()
    val asked = rememberAsked { session.plans.refreshPortfolio() }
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
                    session.plans.saw(session.client.investments.forgetReceipt(c.id, null))
                    session.notices.say("Cierre deshecho")
                }
            }
            if (closing?.renewedInto == null) DeleteAction(c.name, enabled) {
                doing.run(then = { navigator.leave(Place.CdtPage(c.id)) }) {
                    session.client.investments.deleteCdt(c)
                    session.plans.forget(c)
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
                session.plans.saw(session.client.investments.forgetReceipt(c.id, r.date))
                session.notices.say("Intereses quitados")
            }
        }
    }
}

@Composable
fun EditCdtScreen(place: Place.EditCdt) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.plans.portfolio.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val renewing = place.before != null && place.before != place.id
    val title = if (place.before == null) "Agregar CDT" else if (renewing) "Renovar CDT" else "Editar CDT"
    val c = place.before?.let { portfolio?.find(it)?.second ?: return MissingForm(title, portfolio != null) }
    val transaction = rememberSaveable { newId() }
    var showsMore by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable(stateSaver = jsonSaver(CdtForm.serializer())) { mutableStateOf(formOf(c, renewing, place.account, today())) }
    val holder = remember(form.holder, accounts) { HolderReading(form.holder, accounts.orEmpty()) }
    val read = remember(form, holder) { CdtReading(form, isNew = c == null, renewing, holder) }
    // What was imported is already inside; for a new account, the money comes from a bank.
    val sources = cashAccounts(accounts.orEmpty(), holder.currency)
    val source = if (form.hasSource) sources.find { it.id == form.source } else if (holder.chosen != null) null else sources.firstOrNull()
    FormPage(
        title, if (renewing) "Renovar" else "Guardar CDT", navigator::back,
        {
            saving.save(read.isReady, { if (place.before == place.id) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.CdtPage(place.id)) }) {
                val name = form.name.trim()
                session.plans.saw(
                    when {
                        c == null -> session.client.investments.addCdt(place.id, holder.holder(), name, read.terms(), source?.let { Funding(transaction, it.id, it.chargesGmf) })
                        renewing -> session.client.investments.renewCdt(c, place.id, form.opened, read.got!!, name, read.terms())
                        else -> session.client.investments.changeCdt(c, name, read.terms())
                    },
                )
                session.notices.say(if (c == null) "CDT agregado" else if (renewing) "CDT renovado" else "CDT guardado")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !read.isReady, isOffline = !connection.online,
    ) {
        if (renewing) AmountEntry(
            "Recibiste, con el capital", form.received, { form = form.copy(received = it) }, "received", large = true,
            help = "Lo que dice el banco, ya descontada la retención.", error = saving.said(read.receivedError),
        )
        TextEntry("Nombre", form.name, { form = form.copy(name = it) }, "name", error = saving.said(read.nameError), placeholder = "CDT 180 días", limit = 80, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
        if (c == null) HolderFields(holder, { form = form.copy(holder = it) }, saving.said(holder.error))
        AmountEntry(if (renewing) "Capital del nuevo" else "Capital", form.principal, { form = form.copy(principal = it) }, "amount", error = saving.said(read.capitalError))
        TextEntry("Tasa E.A. (%)", form.annual, { form = form.copy(annual = it) }, "rate", error = saving.said(read.annualError), placeholder = "9,5", limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        DateEntry(if (renewing) "Renovado el" else "Abierto el", form.opened, { form = form.copy(opened = it) }, "opened", last = today())
        DateEntry("Vence el", form.maturity, { form = form.copy(maturity = it) }, "maturity", help = if (read.days > 0) pluralize(read.days, "día") else null, error = saving.said(read.maturityError))
        if (form.maturity == null) Chips { listOf(90, 180, 360).forEach { n -> Chip("$n días", on = false, Modifier.testTag("days-$n")) { form = form.copy(maturity = addDays(form.opened, n.toLong())) } } }
        Pick("Paga los intereses", Payout.entries.map { Option(it, it.label) }, form.payout, { form = form.copy(payout = it) }, "payout")
        if (c == null) MoneyAccount("El dinero salió de", "Ya está en la cuenta de inversión", holder.currency, source?.id) { form = form.copy(hasSource = true, source = it) }
        // Something wrong in there has to be seen.
        val isOpen = showsMore || (saving.submitted && read.withholdingError != null)
        Action(if (isOpen) "Menos detalles" else "Más detalles", look = Look.Quiet) { showsMore = !isOpen }
        if (isOpen) {
            Pick("Año de", listOf("365", "360").map { Option(it, "$it días") }, form.dayCount, { form = form.copy(dayCount = it) }, "day-count", help = "Lo dice el certificado.")
            TextEntry("Retención (%)", form.withholding, { form = form.copy(withholding = it) }, "withholding", error = saving.said(read.withholdingError), limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
    }
}

@Composable
private fun Chips(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** Records an interest payment or the end of the CDT, with what really arrived. */
@Composable
fun ReceiveCdtScreen(place: Place.ReceiveCdt) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.plans.portfolio.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val title = if (place.payment != null) "Registrar intereses" else "Registrar el vencimiento"
    val (a, c) = portfolio?.find(place.cdt) ?: return MissingForm(title, portfolio != null)
    val id = rememberSaveable { newId() }
    // Once recorded it is no longer pending: what was typed stays.
    var amount by rememberSaveable { mutableStateOf(toInput(if (place.payment == null) c.atMaturity else c.pending.find { it.date == place.payment }?.interest?.net ?: 0)) }
    var date by rememberSaveable { mutableStateOf(minOf(place.payment ?: c.terms.maturity, today())) }
    var hasChosen by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val to = if (hasChosen) chosen else cashAccounts(accounts.orEmpty(), a.currency).firstOrNull()?.id
    val value = parseAmount(amount)?.takeIf { it > 0 }
    FormPage(
        title, "Registrar", navigator::back,
        {
            saving.save(value != null, { navigator.leave(place) }) {
                session.plans.saw(session.client.investments.receive(c.id, place.payment, CdtReceipt(date, value!!, id, to)))
                session.notices.say(if (place.payment != null) "Intereses registrados" else "${c.name} terminado") {
                    session.plans.saw(session.client.investments.forgetReceipt(c.id, place.payment))
                    session.notices.say("Deshecho")
                }
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && value == null, isOffline = !connection.online,
    ) {
        AmountEntry(
            if (place.payment != null) "Recibiste" else "Recibiste, con el capital", amount, { amount = it }, "amount", large = true,
            help = "Es un cálculo, ya descontada la retención. Cámbialo por lo que dice el banco.", error = saving.said("Escribe cuánto recibiste.".takeIf { value == null }),
        )
        DateEntry("Fecha", date, { date = it }, "date", last = today(), help = "Es antes del vencimiento.".takeIf { place.payment == null && date < c.terms.maturity })
        MoneyAccount("El dinero llegó a", "Se quedó en la cuenta de inversión", a.currency, to) {
            hasChosen = true
            chosen = it
        }
    }
}
