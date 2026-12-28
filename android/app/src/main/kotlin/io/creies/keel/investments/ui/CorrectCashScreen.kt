package io.creies.keel.investments.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.format.format
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.WhenSaved
import io.creies.keel.session.screenModel

/** The cash the platform shows: the difference is saved as an adjustment. */
@Composable
fun CorrectCashScreen(place: Place.CorrectCash) {
    val navigator = LocalNavigator.current
    val portfolio by LocalSession.current.investments.portfolio.collectAsState()
    val a = portfolio?.accounts?.find { it.id == place.account } ?: return MissingForm("Corregir el efectivo", portfolio != null)
    val model = screenModel { draft -> CorrectCashViewModel(a, investments.portfolio, tools, draft, client.transactions::create, client.transactions::delete) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    val (value, difference) = state.read
    FormPage(
        "Corregir el efectivo", "Guardar", navigator::back, { if (value != null && difference == 0L) navigator.leave(place) else model.save() },
        state.attempt.busy, state.attempt.error, isOffline = !state.isOnline,
    ) {
        AmountEntry(
            "Efectivo que muestra la plataforma", state.form.text, { v -> model.edit { copy(text = v) } }, "amount", signed = true, large = true, error = "Ese monto no se puede leer.".takeIf { value == null },
            help = if (difference == 0L) "Es lo que no está invertido." else "Se guarda un ajuste de ${if (LocalHidden.current) "monto oculto" else format(difference, a.currency, signed = true)}. No cuenta como ganancia, gasto ni ingreso.",
            currency = a.currency,
        )
    }
}
