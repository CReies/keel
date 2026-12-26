package io.creies.keel.investments.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.creies.keel.accounts.domain.cashAccounts
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.investments.domain.CdtReceipt
import io.creies.keel.investments.domain.find
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving

/** Records an interest payment or the end of the CDT, with what really arrived. */
@Composable
fun ReceiveCdtScreen(place: Place.ReceiveCdt) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.investments.portfolio.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val title = if (place.payment != null) "Registrar intereses" else "Registrar el vencimiento"
    val (a, c) = portfolio?.find(place.cdt) ?: return MissingForm(title, portfolio != null)
    val id = rememberSaveable { newId() }
    // Once recorded it is no longer pending: what was typed stays.
    var amount by rememberSaveable { mutableStateOf(toInput(if (place.payment == null) c.atMaturity else c.pending.find { it.date == place.payment }?.interest?.net ?: 0)) }
    var date by rememberSaveable { mutableStateOf(minOf(place.payment ?: c.terms.maturity, today())) }
    var hasChosen by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val to = if (hasChosen) chosen else cashAccounts(accounts.orEmpty(), a.currency).firstOrNull()?.id
    val value = parseAmount(amount)?.takeIf { it > 0 }
    FormPage(
        title, "Registrar", navigator::back,
        {
            saving.save(value != null, { navigator.leave(place) }) {
                session.investments.saw(session.client.investments.receive(c.id, place.payment, CdtReceipt(date, value!!, id, to)))
                session.notices.say(if (place.payment != null) "Intereses registrados" else "${c.name} terminado") {
                    session.investments.saw(session.client.investments.forgetReceipt(c.id, place.payment))
                    session.notices.say("Deshecho")
                }
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && value == null, isOffline = !connection.online,
    ) {
        AmountEntry(
            if (place.payment != null) "Recibiste" else "Recibiste, con el capital", amount, { amount = it }, "amount", large = true,
            help = "Es un cálculo, ya descontada la retención. Cámbialo por lo que dice el banco.", error = saving.said("Escribe cuánto recibiste.".takeIf { value == null }),
        )
        DateEntry("Fecha", date, { date = it }, "date", last = today(), help = "Es antes del vencimiento.".takeIf { place.payment == null && date < c.terms.maturity })
        MoneyAccount("El dinero llegó a", "Se quedó en la cuenta de inversión", a.currency, to) {
            hasChosen = true
            chosen = it
        }
    }
}
