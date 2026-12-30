package io.creies.keel.investments.ui.asset

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.format
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.inside
import io.creies.keel.core.format.label
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.priceOf
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.symbol
import io.creies.keel.core.format.today
import io.creies.keel.core.format.unit
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.OperationKind
import io.creies.keel.investments.domain.nameOf
import io.creies.keel.investments.ui.DecimalEntry
import io.creies.keel.investments.ui.MissingForm
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel

/** Records a purchase, a sale or a dividend, or corrects one. */
@Composable
fun OperateScreen(place: Place.Operate) {
    val navigator = LocalNavigator.current
    val assets by LocalSession.current.investments.assets.collectAsState()
    val d = assets[place.asset] ?: return MissingForm(tr("Registrar"), isKnown = false)
    val a = d.asset
    val model = screenModel { draft ->
        val writer = OperationWriter(investments::operate, investments::deleteOperation, investments::rate)
        OperateViewModel(place, d, investments.assets, tools, draft, writer)
    }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    val o = model.operation
    val form = state.form
    val read = state.read.read
    FormPage(
        nameOf(place.kind, a.kind).inside().let { if (o != null) tr("Editar {name}", "name" to it) else tr("Registrar {name}", "name" to it) }, tr("Guardar"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && !read.isReady, isOffline = !state.isOnline,
    ) {
        AmountEntry(tr("Monto en {currency}", "currency" to a.currency.inWords), form.amount, { v -> model.edit { copy(amount = v) } }, "amount", large = true, help = tr("Sin la comisión.").takeIf { place.kind == OperationKind.Buy }, error = state.said(read.amountError), currency = a.currency)
        DateEntry(tr("Fecha"), form.date, model::setDate, "date", last = today())
        if (place.kind != OperationKind.Dividend) {
            val count = read.count
            val value = read.value
            DecimalEntry(
                tr("Unidades"), form.units, { v -> model.edit { copy(units = v) } }, "units", error = state.said(read.unitsError),
                help = if (form.units.isBlank() && read.computed != null) tr("Si lo dejas vacío, {number}: la unidad valía {signOf}\u00a0{number2} el {date}.", "number" to formatDecimal(read.computed), "signOf" to a.currency.symbol, "number2" to formatDecimal(read.known!!.price), "date" to shortDate(read.known.date))
                else if (value != null && value > 0 && count != null && count != "0") tr("Cada una a {amount}.", "amount" to format(priceOf(value, count), a.currency)) else null,
            )
        }
        AmountEntry(if (place.kind == OperationKind.Dividend) tr("Retención") else tr("Comisión"), form.fee, { v -> model.edit { copy(fee = v) } }, "fee", error = state.said(read.feeError), currency = a.currency)
        if (a.currency != mainCurrency()) DecimalEntry(
            tr("{amount} por {big}", "amount" to mainCurrency().label, "big" to a.currency.unit), form.fx, { v -> model.edit { copy(fx = v) } }, "fx", error = state.said(read.fxError),
            help = state.read.rate?.let { tr("Si lo dejas vacío, {number} del {date}.", "number" to formatDecimal(it.rate), "date" to shortDate(it.date)) } ?: tr("Sin ella no se puede separar lo que ganó la moneda."),
        )
        if (o != null) Action(tr("Eliminar"), Modifier.testTag("delete"), Look.Danger, !state.attempt.busy && state.isOnline) { model.delete(o) }
    }
}
