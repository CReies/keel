package io.creies.keel.investments.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.format.format
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind

/** The cash the platform shows: the difference is saved as an adjustment. */
@Composable
fun CorrectCashScreen(place: Place.CorrectCash) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.investments.portfolio.collectAsState()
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
