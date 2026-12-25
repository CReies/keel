package io.creies.keel.investments

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.creies.keel.accounts.domain.cashAccounts
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.TransactionKind
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.PLACES
import io.creies.keel.core.format.format
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.parseDecimal
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving

/** Something of an investment that may not be known yet, or no longer exist. */
@Composable
fun MissingForm(title: String, isKnown: Boolean) {
    val navigator = LocalNavigator.current
    Header(title, onBack = navigator::back, close = true)
    if (isKnown) Empty("Esa inversión no existe.") else Loading()
}

@Composable
fun HolderFields(read: HolderReading, onChange: (HolderForm) -> Unit, error: String?, /** Whether it can be in another currency. */ foreign: Boolean = false) {
    val form = read.form
    if (read.options.isNotEmpty()) Pick(
        "Cuenta de inversión", read.options.map { Option<String?>(it.id, it.name) } + Option(null, "Otra…"), read.chosen?.id,
        { v -> onChange(form.copy(account = v, isNew = v == null)) }, "holder",
    )
    if (read.chosen != null) return
    TextEntry(
        "Banco o plataforma", form.name, { onChange(form.copy(name = it)) }, "holder-name", help = "Keel le crea su cuenta de inversión.", error = error,
        limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Words),
    )
    if (foreign) Pick("Moneda", Currency.entries.map { Option(it, it.label) }, form.currency, { onChange(form.copy(currency = it)) }, "currency")
}

/** Which account the money leaves from or arrives at. Empty: it is in the investment account. */
@Composable
fun MoneyAccount(label: String, stays: String, currency: Currency, chosen: String?, onChange: (String?) -> Unit) {
    val accounts by LocalSession.current.accounts.collectAsState(null)
    Pick(label, cashAccounts(accounts.orEmpty(), currency).map { Option<String?>(it.id, it.name) } + Option(null, stays), chosen, onChange, "money")
}

/** With up to eight decimals. */
@Composable
fun DecimalEntry(label: String, value: String, onChange: (String) -> Unit, tag: String, help: String? = null, error: String? = null, large: Boolean = false) =
    AmountEntry(label, value, onChange, tag, help = help, error = error, large = large, places = PLACES)

/** A value and the day it applies from. */
@Composable
private fun ValueForm(title: String, label: String, help: String?, place: Place, send: suspend (date: String, value: String) -> Unit) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    var text by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(today()) }
    val value = parseDecimal(text)?.takeIf { it != "0" }
    FormPage(
        title, "Guardar", navigator::back,
        {
            saving.save(value != null, { navigator.leave(place) }) {
                send(date, value!!)
                session.notices.say("Guardado")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && value == null, isOffline = !connection.online,
    ) {
        DecimalEntry(label, text, { text = it }, "value", help, saving.said("Escribe un valor mayor que cero.".takeIf { value == null }), large = true)
        DateEntry("Fecha", date, { date = it }, "date", last = today())
    }
}

@Composable
fun WritePriceScreen(place: Place.WritePrice) {
    val session = LocalSession.current
    val assets by session.plans.assets.collectAsState()
    val asset = assets[place.asset]?.asset ?: return MissingForm("Escribir precio", isKnown = false)
    ValueForm("Escribir precio", "Valor de la unidad en ${asset.currency.label.lowercase()}", "Vale desde esa fecha, hasta que haya uno más nuevo.", place) { date, price ->
        session.plans.saw(session.client.investments.setPrice(asset.id, date, price))
    }
}

@Composable
fun WriteRateScreen(place: Place.WriteRate) {
    val session = LocalSession.current
    val isDollar = place.currency == Currency.USD
    ValueForm("Escribir tasa", "Pesos por ${if (isDollar) "dólar" else "euro"}", if (isDollar) "Reemplaza la TRM de ese día." else null, place) { date, rate ->
        session.client.rates.setRate(place.currency, date, rate)
        session.plans.refreshPortfolio()
    }
}

/** The cash the platform shows: the difference is saved as an adjustment. */
@Composable
fun CorrectCashScreen(place: Place.CorrectCash) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.plans.portfolio.collectAsState()
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val a = portfolio?.accounts?.find { it.id == place.account } ?: return MissingForm("Corregir el efectivo", portfolio != null)
    val id = rememberSaveable { newId() }
    var text by rememberSaveable { mutableStateOf(toInput(a.cash)) }
    val value = parseAmount(text)
    val difference = if (value == null) 0 else value - a.cash
    FormPage(
        "Corregir el efectivo", "Guardar", navigator::back,
        {
            if (value != null && difference == 0L) navigator.leave(place)
            else saving.save(value != null, { navigator.leave(place) }) {
                val saved = session.client.transactions.create(TransactionInput(id, today(), TransactionKind.Adjustment, a.id, amount = difference, description = "Ajuste del efectivo"))
                session.notices.say("Efectivo corregido") {
                    session.client.transactions.delete(saved.id, saved.version)
                    session.notices.say("Deshecho")
                }
            }
        },
        saving.busy, saving.error, isOffline = !connection.online,
    ) {
        AmountEntry(
            "Efectivo que muestra la plataforma", text, { text = it }, "amount", signed = true, large = true, error = "Ese monto no se puede leer.".takeIf { value == null },
            help = if (difference == 0L) "Es lo que no está invertido." else "Se guarda un ajuste de ${if (LocalHidden.current) "monto oculto" else format(difference, a.currency, signed = true)}. No cuenta como ganancia, gasto ni ingreso.",
        )
    }
}
