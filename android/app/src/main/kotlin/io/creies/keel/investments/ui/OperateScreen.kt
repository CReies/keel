package io.creies.keel.investments.ui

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
import io.creies.keel.core.format.label
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.priceOf
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.symbol
import io.creies.keel.core.format.today
import io.creies.keel.core.format.unit
import io.creies.keel.investments.domain.OperationKind
import io.creies.keel.investments.domain.nameOf
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.WhenSaved
import io.creies.keel.session.screenModel

/** Records a purchase, a sale or a dividend, or corrects one. */
@Composable
fun OperateScreen(place: Place.Operate) {
    val navigator = LocalNavigator.current
    val assets by LocalSession.current.investments.assets.collectAsState()
    val d = assets[place.asset] ?: return MissingForm("Registrar", isKnown = false)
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
        "${if (o != null) "Editar" else "Registrar"} ${nameOf(place.kind, a.kind).lowercase()}", "Guardar", navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && !read.isReady, isOffline = !state.isOnline,
    ) {
        AmountEntry("Monto en ${a.currency.inWords}", form.amount, { v -> model.edit { copy(amount = v) } }, "amount", large = true, help = "Sin la comisión.".takeIf { place.kind == OperationKind.Buy }, error = state.said(read.amountError), currency = a.currency)
        DateEntry("Fecha", form.date, model::setDate, "date", last = today())
        if (place.kind != OperationKind.Dividend) {
            val count = read.count
            val value = read.value
            DecimalEntry(
                "Unidades", form.units, { v -> model.edit { copy(units = v) } }, "units", error = state.said(read.unitsError),
                help = if (form.units.isBlank() && read.computed != null) "Si lo dejas vacío, ${formatDecimal(read.computed)}: la unidad valía ${a.currency.symbol}\u00a0${formatDecimal(read.known!!.price)} el ${shortDate(read.known.date)}."
                else if (value != null && value > 0 && count != null && count != "0") "Cada una a ${format(priceOf(value, count), a.currency)}." else null,
            )
        }
        AmountEntry(if (place.kind == OperationKind.Dividend) "Retención" else "Comisión", form.fee, { v -> model.edit { copy(fee = v) } }, "fee", error = state.said(read.feeError), currency = a.currency)
        if (a.currency != mainCurrency()) DecimalEntry(
            "${mainCurrency().label} por ${a.currency.unit}", form.fx, { v -> model.edit { copy(fx = v) } }, "fx", error = state.said(read.fxError),
            help = state.read.rate?.let { "Si lo dejas vacío, ${formatDecimal(it.rate)} del ${shortDate(it.date)}." } ?: "Sin ella no se puede separar lo que ganó la moneda.",
        )
        if (o != null) Action("Eliminar", Modifier.testTag("delete"), Look.Danger, !state.attempt.busy && state.isOnline) { model.delete(o) }
    }
}
