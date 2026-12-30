package io.creies.keel.investments.ui.prices

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.label
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.today
import io.creies.keel.core.format.unit
import io.creies.keel.core.language.tr
import io.creies.keel.investments.ui.DecimalEntry
import io.creies.keel.investments.ui.MissingForm
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel

/** A value and the day it applies from. */
@Composable
private fun ValuePage(title: String, label: String, help: String?, place: Place, send: suspend (date: String, value: String) -> Unit) {
    val navigator = LocalNavigator.current
    val model = screenModel { draft -> ValueViewModel(tools, draft, send) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    val form = state.form
    FormPage(
        title, tr("Guardar"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && state.read == null, isOffline = !state.isOnline,
    ) {
        DecimalEntry(label, form.text, { v -> model.edit { copy(text = v) } }, "value", help, state.said(tr("Escribe un valor mayor que cero.").takeIf { state.read == null }), large = true)
        DateEntry(tr("Fecha"), form.date, { v -> model.edit { copy(date = v) } }, "date", last = today())
    }
}

@Composable
fun WritePriceScreen(place: Place.WritePrice) {
    val session = LocalSession.current
    val assets by session.investments.assets.collectAsState()
    val asset = assets[place.asset]?.asset ?: return MissingForm(tr("Escribir precio"), isKnown = false)
    ValuePage(tr("Escribir precio"), tr("Valor de la unidad en {inCurrency}", "inCurrency" to asset.currency.inWords), tr("Vale desde esa fecha, hasta que haya uno más nuevo."), place) { date, price ->
        session.investments.setPrice(asset.id, date, price)
    }
}

@Composable
fun WriteRateScreen(place: Place.WriteRate) {
    val session = LocalSession.current
    val isOfficial = place.currency == Currency.USD && mainCurrency() == Currency.COP
    ValuePage(tr("Escribir tasa"), tr("{amount} por {big}", "amount" to mainCurrency().label, "big" to place.currency.unit), if (isOfficial) tr("Reemplaza la TRM de ese día.") else null, place) { date, rate ->
        session.investments.setRate(place.currency, date, rate)
    }
}
