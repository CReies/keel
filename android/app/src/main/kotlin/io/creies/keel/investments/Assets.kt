package io.creies.keel.investments

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.creies.keel.api.Asset
import io.creies.keel.api.AssetDetail
import io.creies.keel.api.AssetKind
import io.creies.keel.api.AssetPrice
import io.creies.keel.api.ExchangeRate
import io.creies.keel.api.Fund
import io.creies.keel.api.OperationKind
import io.creies.keel.api.PriceSource
import io.creies.keel.cards.Fact
import io.creies.keel.core.design.charts.dashOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.DeleteAction
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.chartLight
import io.creies.keel.core.design.effects.glowing
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.daysBetween
import io.creies.keel.core.format.format
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.priceOf
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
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
import kotlinx.coroutines.delay

/** With the price next to them they would tell the amount: they are hidden with it. */
@Composable
private fun unitsText(count: String) = if (LocalHidden.current) "Unidades ocultas" else "${formatDecimal(count)} ${if (count == "1") "unidad" else "unidades"}"

@Composable
fun AssetScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val assets by session.plans.assets.collectAsState()
    val portfolio by session.plans.portfolio.collectAsState()
    val asked = rememberAsked(id) { session.plans.refreshAsset(id) }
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

/** How the value of the unit has moved. It only says the shape: the figures are above. */
@Composable
private fun PriceLine(d: AssetDetail, modifier: Modifier) {
    val color = palette.chart(palette.inflow)
    val chart = finish.chart
    val stroke = chart.stroke * 1.25f
    val light = chartLight
    val drawn = rememberDrawing("price ${d.asset.id}")
    val points = remember(d.prices) { d.prices.take(120).reversed().map { it.date to it.price.toDouble() } }
    val low = points.minOf { it.second }
    val high = points.maxOf { it.second }
    val days = daysBetween(points.first().first, points.last().first).coerceAtLeast(1)
    Column(modifier, Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().height(72.dp)) {
            val path = Path()
            val dash = dashOf(chart, stroke)
            points.forEachIndexed { i, (date, price) ->
                val x = size.width * daysBetween(points.first().first, date) / days * drawn()
                val part = if (high > low) ((price - low) / (high - low)).toFloat() else 0.5f
                val y = size.height - 4.dp.toPx() - (size.height - 8.dp.toPx()) * part
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            if (light > 0) glowing(light) { wider, alpha -> drawPath(path, color, alpha, Stroke(stroke.toPx() * wider, cap = StrokeCap.Round)) }
            drawPath(path, color, style = Stroke(stroke.toPx(), cap = StrokeCap.Round, pathEffect = dash))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Muted(shortDate(points.first().first))
            Muted(shortDate(points.last().first))
        }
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
                    session.plans.forget(a)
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
        LineRow(end = { Action("Quitar", look = Look.Quiet, enabled = !doing.busy && connection.online) { doing.run { session.plans.saw(session.client.investments.deletePrice(a.id, p.date)) } } }) {
            Text("${a.currency.symbol}\u00a0${formatDecimal(p.price)}")
            Muted(shortDate(p.date))
        }
    }
}

@Composable
fun EditAssetScreen(place: Place.EditAsset) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val assets by session.plans.assets.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val a = if (place.isNew) null else assets[place.id]?.asset ?: return MissingForm("Editar inversión", isKnown = false)
    var kind by rememberSaveable { mutableStateOf(a?.kind ?: AssetKind.Fund) }
    var name by rememberSaveable { mutableStateOf(a?.name.orEmpty()) }
    var fund by rememberSaveable { mutableStateOf(a?.fundCode) }
    var holderForm by rememberSaveable(stateSaver = jsonSaver(HolderForm.serializer())) { mutableStateOf(HolderForm(place.account)) }
    val holder = remember(holderForm, accounts) { HolderReading(holderForm, accounts.orEmpty()) }
    val nameError = "Escribe un nombre para reconocerla.".takeIf { name.isBlank() }
    val isReady = nameError == null && (a != null || holder.error == null)
    FormPage(
        if (a == null) "Agregar fondo o acción" else "Editar inversión", "Guardar", navigator::back,
        {
            saving.save(isReady, { if (a != null) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.AssetPage(place.id)) }) {
                val code = fund.takeIf { kind == AssetKind.Fund }
                val d = if (a != null) session.client.investments.changeAsset(a, name.trim(), kind, code) else session.client.investments.addAsset(place.id, holder.holder(), name.trim(), kind, code)
                session.plans.saw(d)
                session.notices.say("Inversión guardada")
                // It is already saved: if the source does not answer now, it will later.
                if (code != null && code != a?.fundCode) try {
                    session.client.investments.refreshPrices()
                } catch (_: ApiError) {
                }
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        Segment(AssetKind.entries.map { it to it.label }, kind, { kind = it })
        if (kind == AssetKind.Fund) FundPicker(fund, { fund = it }) { if (name.isBlank()) name = it.take(80) }
        TextEntry("Nombre", name, { name = it }, "name", error = saving.said(nameError), limit = 80, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
        if (a == null) HolderFields(holder, { holderForm = it }, saving.said(holder.error), foreign = true)
    }
}

/** The participation is recognized by the value of its unit, which the platform also shows. */
@Composable
private fun FundPicker(value: String?, onChange: (String?) -> Unit, onName: (String) -> Unit) {
    val client = LocalSession.current.client
    var text by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Fund>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val wanted = text.trim()
    LaunchedEffect(wanted) {
        error = null
        found = null
        if (wanted.length < 3) return@LaunchedEffect
        delay(300)
        try {
            found = client.investments.funds(wanted)
        } catch (e: ApiError) {
            error = e.message
        }
    }
    TextEntry("Buscar el fondo", text, { text = it }, "fund-search", help = "Con el nombre o la entidad. Su valor se actualiza solo desde datos públicos.", placeholder = "acciones", limit = 80)
    if (wanted.length > 2) {
        val list = found
        when {
            error != null -> Problem(error.orEmpty())
            list == null -> Muted("Buscando…")
            list.isEmpty() -> Muted("Ningún fondo coincide. Puedes escribir su precio a mano.")
            else -> Column(Modifier.selectableGroup()) {
                list.forEach { f ->
                    val on = f.code == value
                    Row(
                        Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton) {
                            onChange(f.code)
                            onName(tidy(f.name))
                        }.padding(vertical = 10.dp).testTag("fund"),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Badge(if (on) Icons.Check else Pictures.Growth, if (on) palette.accent else palette.muted)
                        Column(Modifier.weight(1f)) {
                            Text(tidy(f.name), fontWeight = if (on) Strong else null)
                            Muted("${f.entity}. Participación ${f.participation}, unidad a $\u00a0${formatDecimal(f.price)} el ${shortDate(f.date)}")
                        }
                    }
                }
            }
        }
    }
    if (value != null) Action("Mejor escribir el precio a mano", look = Look.Quiet) { onChange(null) }
}

/** Records a purchase, a sale or a dividend, or corrects one. */
@Composable
fun OperateScreen(place: Place.Operate) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val assets by session.plans.assets.collectAsState()
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val d = assets[place.asset] ?: return MissingForm("Registrar", isKnown = false)
    val a = d.asset
    val id = rememberSaveable { place.operation ?: newId() }
    // As it was when opened: once deleted it is no longer in the list.
    val o = remember { d.operations.find { it.id == place.operation } }
    var form by rememberSaveable(stateSaver = jsonSaver(OperationForm.serializer())) { mutableStateOf(formOf(o)) }
    val read = remember(form, d) { OperationReading(form, place.kind, d) }
    val name = nameOf(place.kind, a.kind)
    var rate by remember { mutableStateOf<ExchangeRate?>(null) }
    if (a.currency != Currency.COP) LaunchedEffect(form.date) {
        rate = try {
            session.client.rates.rates(form.date).find { it.currency == a.currency }
        } catch (_: ApiError) {
            null
        }
    }
    FormPage(
        "${if (o != null) "Editar" else "Registrar"} ${name.lowercase()}", "Guardar", navigator::back,
        {
            saving.save(read.isReady, { navigator.leave(place) }) {
                session.plans.saw(session.client.investments.operate(a.id, read.operation(id, o?.version ?: 0)))
                // It was just created: its version is the first one.
                session.notices.say("$name: guardado", if (o != null) null else suspend {
                    session.plans.saw(session.client.investments.deleteOperation(a.id, id, 1))
                    session.notices.say("Deshecho")
                })
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !read.isReady, isOffline = !connection.online,
    ) {
        AmountEntry("Monto en ${a.currency.label.lowercase()}", form.amount, { form = form.copy(amount = it) }, "amount", large = true, help = "Sin la comisión.".takeIf { place.kind == OperationKind.Buy }, error = saving.said(read.amountError))
        DateEntry("Fecha", form.date, { form = form.copy(date = it) }, "date", last = today())
        if (place.kind != OperationKind.Dividend) {
            val count = read.count
            val value = read.value
            DecimalEntry(
                "Unidades", form.units, { form = form.copy(units = it) }, "units", error = saving.said(read.unitsError),
                help = if (form.units.isBlank() && read.computed != null) "Si lo dejas vacío, ${formatDecimal(read.computed)}: la unidad valía $\u00a0${formatDecimal(read.known!!.price)} el ${shortDate(read.known.date)}."
                else if (value != null && value > 0 && count != null && count != "0") "Cada una a ${format(priceOf(value, count), a.currency)}." else null,
            )
        }
        AmountEntry(if (place.kind == OperationKind.Dividend) "Retención" else "Comisión", form.fee, { form = form.copy(fee = it) }, "fee", error = saving.said(read.feeError))
        if (a.currency != Currency.COP) DecimalEntry(
            "Pesos por ${if (a.currency == Currency.USD) "dólar" else "euro"}", form.fx, { form = form.copy(fx = it) }, "fx", error = saving.said(read.fxError),
            help = rate?.let { "Si lo dejas vacío, ${formatDecimal(it.rate)} del ${shortDate(it.date)}." } ?: "Sin ella no se puede separar lo que ganó la moneda.",
        )
        if (o != null) Action("Eliminar", Modifier.testTag("delete"), Look.Danger, !saving.busy && connection.online) {
            saving.save(isReady = true, { navigator.leave(place) }) {
                session.plans.saw(session.client.investments.deleteOperation(a.id, o.id, o.version))
                session.notices.say("$name: eliminado") {
                    session.plans.saw(session.client.investments.operate(a.id, o.copy(version = 0)))
                    session.notices.say("Recuperado")
                }
            }
        }
    }
}
