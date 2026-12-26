package io.creies.keel.investments.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.format
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.priceOf
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.investments.domain.ExchangeRate
import io.creies.keel.investments.domain.OperationForm
import io.creies.keel.investments.domain.OperationKind
import io.creies.keel.investments.domain.OperationReading
import io.creies.keel.investments.domain.formOf
import io.creies.keel.investments.domain.nameOf
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving

/** Records a purchase, a sale or a dividend, or corrects one. */
@Composable
fun OperateScreen(place: Place.Operate) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val assets by session.investments.assets.collectAsState()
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
                session.investments.saw(session.client.investments.operate(a.id, read.operation(id, o?.version ?: 0)))
                // It was just created: its version is the first one.
                session.notices.say("$name: guardado", if (o != null) null else suspend {
                    session.investments.saw(session.client.investments.deleteOperation(a.id, id, 1))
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
                session.investments.saw(session.client.investments.deleteOperation(a.id, o.id, o.version))
                session.notices.say("$name: eliminado") {
                    session.investments.saw(session.client.investments.operate(a.id, o.copy(version = 0)))
                    session.notices.say("Recuperado")
                }
            }
        }
    }
}
