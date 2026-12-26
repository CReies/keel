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
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.DeleteAction
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.shortDate
import io.creies.keel.investments.domain.Asset
import io.creies.keel.investments.domain.AssetDetail
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.AssetPrice
import io.creies.keel.investments.domain.OperationKind
import io.creies.keel.investments.domain.PriceSource
import io.creies.keel.investments.domain.nameOf
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.rememberDoing

/** With the price next to them they would tell the amount: they are hidden with it. */
@Composable
private fun unitsText(count: String) = if (LocalHidden.current) "Unidades ocultas" else "${formatDecimal(count)} ${if (count == "1") "unidad" else "unidades"}"

@Composable
fun AssetScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val assets by session.investments.assets.collectAsState()
    val portfolio by session.investments.portfolio.collectAsState()
    val asked = rememberAsked(id) { session.investments.refreshAsset(id) }
    val d = assets[id]
    // Without having opened it before, at least what the portfolio knows.
    val a = d?.asset ?: portfolio?.accounts?.firstNotNullOfOrNull { x -> x.assets.find { it.id == id } }
    Header(a?.name.orEmpty(), onBack = navigator::back) {
        if (d != null) Action("Editar", Modifier.testTag("edit-asset"), Look.Quiet) { navigator.open(Place.EditAsset(d.asset.id, isNew = false, null, now())) }
    }
    if (a == null) return Unseen(asked)
    val typed = d?.prices.orEmpty().filter { it.source == PriceSource.Manual }
    Page(Modifier.fillMaxSize().testTag("asset-page"), 32.dp) {
        item("head") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
                BigFigure(a.value, a.currency)
                if (a.isHeld) Text(unitsText(a.units) + (a.price?.let { " a ${a.currency.symbol}\u00a0${formatDecimal(it.price)}, ${it.source.label} el ${shortDate(it.date)}." } ?: ". Sin precio: se muestra lo que costó."))
                if (a.stale) Muted("La fuente no respondió la última vez. Se conserva el último valor.")
            }
        }
        if (d != null) {
            if (d.prices.size > 2) item("line") { PriceLine(d, Modifier.padding(horizontal = Edge, vertical = 12.dp)) }
            item("actions") { AssetActions(d) }
        }
        item("gain") { Gains(a) }
        if (d == null) return@Page
        item("operations") {
            Column(Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
                Title("Operaciones")
                if (d.operations.isEmpty()) Muted("Registra lo que compraste, con su fecha y lo que costó.")
            }
        }
        items(d.operations, { it.id }) { o ->
            Column(Modifier.animateItem().testTag("operation")) {
                Column(Modifier.padding(horizontal = Edge)) { Rule() }
                LineRow(
                    onClick = { navigator.open(Place.Operate(a.id, o.kind, o.id, now())) },
                    icon = { Badge(if (o.kind == OperationKind.Dividend) Pictures.Percent else if (o.kind == OperationKind.Buy) Pictures.Growth else Pictures.Cash, if (o.kind == OperationKind.Buy) palette.inflow else palette.income) },
                    end = { Amount(o.amount, a.currency) },
                ) {
                    Text(nameOf(o.kind, a.kind))
                    Muted(shortDate(o.date) + if (o.kind == OperationKind.Dividend) "" else ". ${unitsText(o.units)}")
                }
            }
        }
        if (typed.isNotEmpty()) item("typed") { Title("Precios escritos a mano", Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 10.dp)) }
        items(typed, { "price ${it.date}" }) { TypedPrice(a, it, Modifier.animateItem()) }
    }
}

@Composable
private fun AssetActions(d: AssetDetail) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    val a = d.asset
    fun operate(kind: OperationKind) = navigator.open(Place.Operate(a.id, kind, null, now()))
    Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
        Buttons {
            Action(nameOf(OperationKind.Buy, a.kind), Modifier.testTag("buy"), if (d.operations.isEmpty()) Look.Strong else Look.Plain) { operate(OperationKind.Buy) }
            if (a.isHeld) Action(nameOf(OperationKind.Sell, a.kind), Modifier.testTag("sell")) { operate(OperationKind.Sell) }
            if (d.operations.isNotEmpty()) Action(nameOf(OperationKind.Dividend, a.kind), Modifier.testTag("dividend")) { operate(OperationKind.Dividend) }
            Action("Escribir precio", Modifier.testTag("write-price"), Look.Quiet) { navigator.open(Place.WritePrice(a.id, now())) }
            if (d.operations.isEmpty()) DeleteAction(a.name, !doing.busy && connection.online) {
                doing.run(then = { navigator.leave(Place.AssetPage(a.id)) }) {
                    session.client.investments.deleteAsset(a)
                    session.investments.forget(a)
                    session.notices.say("${a.name} eliminado")
                }
            }
        }
    }
}

@Composable
private fun Gains(a: Asset) {
    val isFund = a.kind == AssetKind.Fund
    Column(Modifier.padding(top = 20.dp)) {
        Title("Ganancia", Modifier.padding(start = Edge, end = Edge, bottom = 10.dp))
        Fact("Lo que tienes costó", a.currency, a.cost)
        Fact("Ganas si vendes hoy", a.currency, a.unrealized, signed = true)
        if (a.realized != 0L) Fact(if (isFund) "De lo que retiraste" else "De lo que vendiste", a.currency, a.realized, signed = true)
        if (a.dividends != 0L) Fact(if (isFund) "Rendimientos" else "Dividendos", a.currency, a.dividends, signed = true)
        Fact("En total", a.currency, a.gain, signed = true)
        a.local?.let {
            Text("En pesos", Modifier.padding(start = Edge, end = Edge, top = 16.dp, bottom = 8.dp), fontWeight = Strong)
            Fact("Por la inversión", Currency.COP, it.asset, signed = true)
            Fact(if (a.currency == Currency.USD) "Por el dólar" else "Por el euro", Currency.COP, it.currency, signed = true)
            Fact("En total", Currency.COP, it.asset + it.currency, signed = true)
        }
    }
}

@Composable
private fun TypedPrice(a: Asset, p: AssetPrice, modifier: Modifier) {
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(end = { Action("Quitar", look = Look.Quiet, enabled = !doing.busy && connection.online) { doing.run { session.investments.saw(session.client.investments.deletePrice(a.id, p.date)) } } }) {
            Text("${a.currency.symbol}\u00a0${formatDecimal(p.price)}")
            Muted(shortDate(p.date))
        }
    }
}
