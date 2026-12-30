package io.creies.keel.investments.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.format.format
import io.creies.keel.core.language.tr
import io.creies.keel.investments.ui.prices.CorrectCashViewModel
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel

/** The cash the platform shows: the difference is saved as an adjustment. */
@Composable
fun CorrectCashScreen(place: Place.CorrectCash) {
    val navigator = LocalNavigator.current
    val portfolio by LocalSession.current.investments.portfolio.collectAsState()
    val a = portfolio?.accounts?.find { it.id == place.account } ?: return MissingForm(tr("Corregir el efectivo"), portfolio != null)
    val model = screenModel { draft -> CorrectCashViewModel(a, investments.portfolio, tools, draft, client.transactions::create, client.transactions::delete) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    val (value, difference) = state.read
    FormPage(
        tr("Corregir el efectivo"), tr("Guardar"), navigator::back, { if (value != null && difference == 0L) navigator.leave(place) else model.save() },
        state.attempt.busy, state.attempt.error, isOffline = !state.isOnline,
    ) {
        AmountEntry(
            tr("Efectivo que muestra la plataforma"), state.form.text, { v -> model.edit { copy(text = v) } }, "amount", signed = true, large = true, error = tr("Ese monto no se puede leer.").takeIf { value == null },
            help = if (difference == 0L) tr("Es lo que no está invertido.") else tr("Se guarda un ajuste de {amount}. No cuenta como ganancia, gasto ni ingreso.", "amount" to if (LocalHidden.current) tr("monto oculto") else format(difference, a.currency, signed = true)),
            currency = a.currency,
        )
    }
}
