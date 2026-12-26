package io.creies.keel.investments.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.parseDecimal
import io.creies.keel.core.format.today
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving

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
    val assets by session.investments.assets.collectAsState()
    val asset = assets[place.asset]?.asset ?: return MissingForm("Escribir precio", isKnown = false)
    ValueForm("Escribir precio", "Valor de la unidad en ${asset.currency.label.lowercase()}", "Vale desde esa fecha, hasta que haya uno más nuevo.", place) { date, price ->
        session.investments.saw(session.client.investments.setPrice(asset.id, date, price))
    }
}

@Composable
fun WriteRateScreen(place: Place.WriteRate) {
    val session = LocalSession.current
    val isDollar = place.currency == Currency.USD
    ValueForm("Escribir tasa", "Pesos por ${if (isDollar) "dólar" else "euro"}", if (isDollar) "Reemplaza la TRM de ese día." else null, place) { date, rate ->
        session.client.rates.setRate(place.currency, date, rate)
        session.investments.refreshPortfolio()
    }
}
