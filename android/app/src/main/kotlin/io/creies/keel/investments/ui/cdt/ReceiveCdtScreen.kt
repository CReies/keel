package io.creies.keel.investments.ui.cdt

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.find
import io.creies.keel.investments.ui.MissingForm
import io.creies.keel.investments.ui.MoneyAccount
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel

/** Records an interest payment or the end of the CDT, with what really arrived. */
@Composable
fun ReceiveCdtScreen(place: Place.ReceiveCdt) {
    val navigator = LocalNavigator.current
    val portfolio by LocalSession.current.investments.portfolio.collectAsState()
    val title = if (place.payment != null) tr("Registrar intereses") else tr("Registrar el vencimiento")
    val (a, c) = portfolio?.find(place.cdt) ?: return MissingForm(title, portfolio != null)
    val model = screenModel { draft -> ReceiveCdtViewModel(place, a, c, accounts, tools, draft, investments::receive, investments::forgetReceipt) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    val form = state.form
    val read = state.read
    FormPage(
        title, tr("Registrar"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && read.amountError != null, isOffline = !state.isOnline,
    ) {
        AmountEntry(
            if (place.payment != null) tr("Recibiste") else tr("Recibiste, con el capital"), form.amount, { v -> model.edit { copy(amount = v) } }, "amount", large = true,
            help = tr("Es un cálculo, ya descontada la retención. Cámbialo por lo que dice el banco."), error = state.said(read.amountError),
            currency = a.currency,
        )
        DateEntry(tr("Fecha"), form.date, { v -> model.edit { copy(date = v) } }, "date", last = today(), help = tr("Es antes del vencimiento.").takeIf { place.payment == null && form.date < c.terms.maturity })
        MoneyAccount(tr("El dinero llegó a"), tr("Se quedó en la cuenta de inversión"), a.currency, read.to) { v -> model.edit { copy(hasChosen = true, account = v) } }
    }
}
