package io.creies.keel.investments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.api.CdtStatus
import io.creies.keel.api.InvestmentAccount
import io.creies.keel.api.Portfolio
import io.creies.keel.cards.Fact
import io.creies.keel.core.design.charts.Key
import io.creies.keel.core.design.charts.Portions
import io.creies.keel.core.design.charts.Tone
import io.creies.keel.core.design.charts.toneOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Fold
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.percentOf
import io.creies.keel.core.format.relativeDay
import io.creies.keel.core.format.shortDate
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.panel.percentText
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.rememberDoing
import io.creies.keel.transactions.Buttons
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun InvestmentsScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.plans.portfolio.collectAsState()
    val asked = rememberAsked { session.plans.refreshPortfolio() }
    Header("Inversiones", onBack = navigator::back)
    val p = portfolio ?: return Unseen(asked)
    Page(Modifier.fillMaxSize().testTag("portfolio"), 32.dp) {
        if (p.accounts.isEmpty()) item("none") { Text("Agrega tus CDT, fondos y acciones para ver cuánto valen hoy y cuánto han ganado.", Modifier.padding(horizontal = Edge, vertical = 16.dp)) }
        p.totals.forEach { t ->
            item("total ${t.currency}") {
                Column(Modifier.padding(start = Edge, end = Edge, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
                    BigFigure(t.value, t.currency, first = t == p.totals.first())
                    Gain(t.gain, t.value, t.currency)
                    Spread(p.accounts.filter { it.currency == t.currency })
                }
            }
        }
        item("add") { AddActions(null, isFirst = p.accounts.isEmpty()) }
        p.accounts.forEach { a ->
            item(a.id) {
                Row(Modifier.fillMaxWidth().padding(start = Edge, end = 10.dp, top = 20.dp, bottom = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Title(a.name, Modifier.weight(1f))
                    Action("Ver", Modifier.testTag("see-account"), Look.Quiet) { navigator.open(Place.InvestmentPage(a.id)) }
                }
            }
            item("holdings ${a.id}") { Holdings(a) }
        }
        item("prices") { Prices(p) }
    }
}

@Composable
private fun AddActions(account: String?, isFirst: Boolean = false) {
    val navigator = LocalNavigator.current
    Column(Modifier.padding(horizontal = Edge)) {
        Buttons {
            Action("Agregar CDT", Modifier.testTag("add-cdt"), if (isFirst) Look.Strong else Look.Plain) { navigator.open(Place.EditCdt(newId(), null, account, now())) }
            Action("Agregar fondo o acción", Modifier.testTag("add-asset")) { navigator.open(Place.EditAsset(newId(), isNew = true, account, now())) }
        }
    }
}

@Composable
private fun Gain(gain: Long, value: Long, currency: Currency) {
    if (gain == 0L) return
    val percent = percentOf(abs(gain), value - gain)
    Text(
        "${if (gain > 0) "Has ganado" else "Has perdido"} ${said(abs(gain), currency)}${if (percent.isEmpty()) "" else ", $percent de lo invertido"}.",
        color = if (gain > 0) palette.inflow else palette.alert,
    )
}

/** In what the money is, from what weighs the most to what weighs the least. */
@Composable
private fun Spread(accounts: List<InvestmentAccount>) {
    val p = palette
    val held = accounts.flatMap { a -> a.cdts.filter { it.status != CdtStatus.Closed }.map { it.name to it.value } + a.assets.filter { it.isHeld }.map { it.name to it.value } }.filter { it.second > 0 }.sortedByDescending { it.second }
    val cash = accounts.sumOf { it.cash }.coerceAtLeast(0)
    val whole = held.sumOf { it.second } + cash
    if (held.size + (if (cash > 0) 1 else 0) < 2) return
    // The small ones together: there are as many as colors tell apart.
    val shown = held.take(p.hues.size - 1)
    val rest = held.drop(shown.size).sumOf { it.second }
    val parts = shown.mapIndexed { i, (name, cents) -> Triple(name, cents, p.toneOf(i)) } +
        listOfNotNull(Triple("Lo demás", rest, p.toneOf(p.hues.lastIndex)).takeIf { rest > 0 }, Triple("Efectivo", cash, Tone(p.border)).takeIf { cash > 0 })
    Portions(parts.map { it.second to it.third }, whole)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.forEach { (name, cents, tone) -> Key("$name ${percentText((cents * 100.0 / whole).roundToInt())}", tone.color, dot = tone.dot) }
    }
}

@Composable
private fun Holdings(a: InvestmentAccount) {
    val navigator = LocalNavigator.current
    var showsClosed by rememberSaveable(a.id) { mutableStateOf(false) }
    val (closed, open) = a.cdts.partition { it.status == CdtStatus.Closed }
    val (held, sold) = a.assets.partition { it.isHeld || it.gain == 0L }
    Column {
        open.forEach { c ->
            Holding(
                c.name, listOf("CDT al ${c.terms.annual.replace('.', ',')}\u00a0%. ${if (c.status == CdtStatus.Matured) "Venció" else "Vence"} el ${shortDate(c.terms.maturity)}, ${relativeDay(c.terms.maturity)}"),
                Pictures.Bank, if (c.pending.isNotEmpty()) "Tiene intereses por registrar" else null, { Amount(c.value, a.currency) },
            ) { navigator.open(Place.CdtPage(c.id)) }
        }
        held.forEach { x ->
            val notes = if (!x.isHeld) listOf("Sin unidades todavía") else listOfNotNull("${if (x.gain < 0) "Pierde" else "Gana"} ${said(abs(x.gain), a.currency)}${x.price?.let { ". Precio del ${shortDate(it.date)}" }.orEmpty()}", "La fuente no respondió la última vez".takeIf { x.stale })
            Holding(x.name, notes, Pictures.Growth, null, { Amount(x.value, a.currency) }) { navigator.open(Place.AssetPage(x.id)) }
        }
        Fact("Efectivo sin invertir", a.currency, a.cash)
        if (a.cash < 0) Muted("Está en negativo: falta registrar una transferencia hacia esta cuenta, o corregir el efectivo.", Modifier.padding(horizontal = Edge))
        if (closed.size + sold.size > 0) {
            Fold("las terminadas", closed.size + sold.size, showsClosed) { showsClosed = it }
            if (showsClosed) {
                closed.forEach { c -> Holding(c.name, listOfNotNull(c.closing?.let { "Terminó el ${shortDate(it.date)}" }), Icons.Check, null, { Amount(c.earned.net, a.currency, signed = true) }) { navigator.open(Place.CdtPage(c.id)) } }
                sold.forEach { x -> Holding(x.name, listOf("Sin unidades"), Icons.Check, null, { Amount(x.gain, a.currency, signed = true) }) { navigator.open(Place.AssetPage(x.id)) } }
            }
        }
    }
}

@Composable
private fun Holding(name: String, notes: List<String>, icon: ImageVector, warning: String?, end: @Composable () -> Unit, onClick: () -> Unit) = Column(Modifier.testTag("holding")) {
    Column(Modifier.padding(horizontal = Edge)) { Rule() }
    LineRow(onClick = onClick, icon = { Badge(icon, if (icon == Icons.Check) palette.muted else palette.inflow) }, end = end) {
        Text(name)
        notes.forEach { Muted(it) }
        if (warning != null) Problem(warning)
    }
}

/** The rates of the currencies in use, and the published values. */
@Composable
private fun Prices(p: Portfolio) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    val foreign = listOf(Currency.USD, Currency.EUR).filter { c -> accounts.orEmpty().any { it.currency == c && !it.archived } }
    val updates = Currency.USD in foreign || p.accounts.any { a -> a.assets.any { it.fundCode != null } }
    if (foreign.isEmpty() && !updates) return
    Column(Modifier.padding(start = Edge, end = Edge, top = 28.dp), Arrangement.spacedBy(8.dp)) {
        Title("Precios")
        foreign.forEach { c ->
            val r = p.rates.find { it.currency == c }
            val name = if (c == Currency.USD) "del dólar" else "del euro"
            Text(r?.let { "${rateName(it)}, del ${shortDate(it.date)}." } ?: "Falta la tasa $name.")
            if (r?.stale == true) Muted("La fuente no respondió la última vez.")
            Action("Escribir la $name", Modifier.testTag("write-rate")) { navigator.open(Place.WriteRate(c, now())) }
        }
        if (updates) Action(if (doing.busy) "Actualizando…" else "Actualizar precios", enabled = !doing.busy && connection.online) {
            doing.run {
                val all = session.client.investments.refreshPrices()
                session.plans.refreshPortfolio()
                session.notices.say(if (all) "Precios al día" else "Una fuente no respondió. Se conservan los últimos precios.")
            }
        }
    }
}

@Composable
fun InvestmentScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.plans.portfolio.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val asked = rememberAsked { session.plans.refreshPortfolio() }
    val a = portfolio?.accounts?.find { it.id == id }
    Header(a?.name ?: accounts?.find { it.id == id }?.name.orEmpty(), onBack = navigator::back) {
        Action("Movimientos", look = Look.Quiet) { navigator.open(Place.AccountPage(id)) }
    }
    if (portfolio == null) return Unseen(asked)
    if (a == null) return Empty("Esta cuenta no tiene inversiones activas.")
    Page(Modifier.fillMaxSize().testTag("investment-page"), 32.dp) {
        item("head") {
            Column(Modifier.padding(start = Edge, end = Edge, bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
                BigFigure(a.value, a.currency)
                Gain(a.gain, a.value, a.currency)
                Spread(listOf(a))
            }
        }
        item("holdings") { Holdings(a) }
        item("cash") { Action("Corregir el efectivo", Modifier.padding(start = 10.dp, top = 4.dp).testTag("correct-cash"), Look.Quiet) { navigator.open(Place.CorrectCash(a.id, now())) } }
        item("add") { AddActions(a.id) }
    }
}
