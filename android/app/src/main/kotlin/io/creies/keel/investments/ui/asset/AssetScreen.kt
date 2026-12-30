package io.creies.keel.investments.ui.asset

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
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.DeleteAction
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.saidUnits
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.capital
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.symbol
import io.creies.keel.core.format.theUnit
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.Asset
import io.creies.keel.investments.domain.AssetDetail
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.AssetPrice
import io.creies.keel.investments.domain.OperationKind
import io.creies.keel.investments.domain.PriceSource
import io.creies.keel.investments.domain.nameOf
import io.creies.keel.investments.ui.prices.PriceLine
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.DELETE
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.WhenEnded
import io.creies.keel.session.screen.rememberAsked
import io.creies.keel.session.screen.screenModel

/** With the price next to them they would tell the amount: they are hidden with it. */
@Composable
private fun unitsText(count: String) = saidUnits(count).capital()

@Composable
fun AssetScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val assets by session.investments.assets.collectAsState()
    val portfolio by session.investments.portfolio.collectAsState()
    val asked = rememberAsked(id) { session.investments.refreshAsset(id) }
    val model = screenModel { AssetViewModel(tools, investments::delete, investments::deletePrice) }
    WhenEnded(model.tasks) { if (it == DELETE) navigator.leave(Place.AssetPage(id)) }
    val d = assets[id]
    // Without having opened it before, at least what the portfolio knows.
    val a = d?.asset ?: portfolio?.accounts?.firstNotNullOfOrNull { x -> x.assets.find { it.id == id } }
    Header(a?.name.orEmpty(), onBack = navigator::back) {
        if (d != null) Action(tr("Editar"), Modifier.testTag("edit-asset"), Look.Quiet) { navigator.open(Place.EditAsset(d.asset.id, isNew = false, null, now())) }
    }
    if (a == null) return Unseen(asked)
    val typed = d?.prices.orEmpty().filter { it.source == PriceSource.Manual }
    Page(Modifier.fillMaxSize().testTag("asset-page"), 32.dp) {
        item("head") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
                BigFigure(a.value, a.currency)
                if (a.isHeld) Text(a.price?.let {
                    tr("{units} a {price}, {source} el {date}.", "units" to unitsText(a.units), "price" to "${a.currency.symbol}\u00a0${formatDecimal(it.price)}", "source" to it.source.label, "date" to shortDate(it.date))
                } ?: tr("{units}. Sin precio: se muestra lo que costó.", "units" to unitsText(a.units)))
                if (a.stale) Muted(tr("La fuente no respondió la última vez. Se conserva el último valor."))
            }
        }
        if (d != null) {
            if (d.prices.size > 2) item("line") { PriceLine(d, Modifier.padding(horizontal = Edge, vertical = 12.dp)) }
            item("actions") { AssetActions(d, model) }
        }
        item("gain") { Gains(a) }
        if (d == null) return@Page
        item("operations") {
            Column(Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
                Title(tr("Operaciones"))
                if (d.operations.isEmpty()) Muted(tr("Registra lo que compraste, con su fecha y lo que costó."))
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
        if (typed.isNotEmpty()) item("typed") { Title(tr("Precios escritos a mano"), Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 10.dp)) }
        items(typed, { "price ${it.date}" }) { TypedPrice(a, it, model, Modifier.animateItem()) }
    }
}

@Composable
private fun AssetActions(d: AssetDetail, model: AssetViewModel) {
    val navigator = LocalNavigator.current
    val state by model.state.collectAsState()
    val a = d.asset
    fun operate(kind: OperationKind) = navigator.open(Place.Operate(a.id, kind, null, now()))
    Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
        Buttons {
            Action(nameOf(OperationKind.Buy, a.kind), Modifier.testTag("buy"), if (d.operations.isEmpty()) Look.Strong else Look.Plain) { operate(OperationKind.Buy) }
            if (a.isHeld) Action(nameOf(OperationKind.Sell, a.kind), Modifier.testTag("sell")) { operate(OperationKind.Sell) }
            if (d.operations.isNotEmpty()) Action(nameOf(OperationKind.Dividend, a.kind), Modifier.testTag("dividend")) { operate(OperationKind.Dividend) }
            Action(tr("Escribir precio"), Modifier.testTag("write-price"), Look.Quiet) { navigator.open(Place.WritePrice(a.id, now())) }
            if (d.operations.isEmpty()) DeleteAction(a.name, state.can(DELETE)) { model.delete(a) }
        }
    }
}

@Composable
private fun Gains(a: Asset) {
    val isFund = a.kind == AssetKind.Fund
    Column(Modifier.padding(top = 20.dp)) {
        Title(tr("Ganancia"), Modifier.padding(start = Edge, end = Edge, bottom = 10.dp))
        Fact(tr("Lo que tienes costó"), a.currency, a.cost)
        Fact(tr("Ganas si vendes hoy"), a.currency, a.unrealized, signed = true)
        if (a.realized != 0L) Fact(if (isFund) tr("De lo que retiraste") else tr("De lo que vendiste"), a.currency, a.realized, signed = true)
        if (a.dividends != 0L) Fact(if (isFund) tr("Rendimientos") else tr("Dividendos"), a.currency, a.dividends, signed = true)
        Fact(tr("En total"), a.currency, a.gain, signed = true)
        a.local?.let {
            Text(tr("En {nameOf}", "nameOf" to mainCurrency().inWords), Modifier.padding(start = Edge, end = Edge, top = 16.dp, bottom = 8.dp), fontWeight = Strong)
            Fact(tr("Por la inversión"), mainCurrency(), it.asset, signed = true)
            Fact(tr("Por {theCurrency}", "theCurrency" to a.currency.theUnit), mainCurrency(), it.currency, signed = true)
            Fact(tr("En total"), mainCurrency(), it.asset + it.currency, signed = true)
        }
    }
}

@Composable
private fun TypedPrice(a: Asset, p: AssetPrice, model: AssetViewModel, modifier: Modifier) {
    val state by model.state.collectAsState()
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(end = { Action(tr("Quitar"), look = Look.Quiet, enabled = state.can(p.date)) { model.forgetPrice(a, p.date) } }) {
            Text("${a.currency.symbol}\u00a0${formatDecimal(p.price)}")
            Muted(shortDate(p.date))
        }
    }
}
