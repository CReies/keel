package io.creies.keel.accounts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.Chip
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Labelled
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.Currency
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.WhenSaved
import io.creies.keel.session.screenModel
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.formOf

/** Creates an account or edits the one it receives. */
@Composable
fun EditAccountScreen(place: Place.EditAccount) {
    val navigator = LocalNavigator.current
    val all by LocalSession.current.accounts.collectAsState(null)
    val a = if (place.isNew) null else all?.find { it.id == place.id }
    if (a == null && !place.isNew) {
        Header("Editar cuenta", onBack = navigator::back, close = true)
        return if (all == null) Loading() else Empty("Esa cuenta no existe.")
    }
    val model = screenModel { draft ->
        val writer = AccountWriter(client.accounts::addAccount, client.accounts::changeAccount) { id ->
            client.transactions.transactions(Filter(account = id, kind = TransactionKind.Opening), limit = 1).transactions.firstOrNull()
        }
        EditAccountViewModel(place, a, accounts, tools, draft, writer)
    }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) {
        when (val ending = model.ending) {
            Ending.Leave -> navigator.leave(place)
            Ending.Stay -> Unit
            is Ending.Holdings -> if (navigator.here == place) navigator.replace(Place.InvestmentPage(ending.account))
            is Ending.Opening -> navigator.replace(Place.Record(formOf(ending.transaction), now()))
        }
    }
    val form = state.form
    val read = state.read
    val enabled = !state.attempt.busy && state.isOnline
    FormPage(
        if (a == null) "Agregar cuenta" else "Editar cuenta", "Guardar cuenta", navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && !read.isReady, isOffline = !state.isOnline,
    ) {
        TextEntry("Nombre", form.name, { v -> model.edit { copy(name = v) } }, "name", error = state.said(read.nameError), limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Words))
        Labelled("Tipo") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // A loan is only created from the loans.
                AccountKind.entries.filter { it != AccountKind.Loan }.forEach { k -> Chip(k.label, k == form.kind, Modifier.testTag("kind-${k.name}")) { model.edit { copy(kind = k) } } }
            }
        }
        if (a == null && form.kind == AccountKind.Investment) Muted("Un comisionista o una plataforma. Al guardarla agregas lo que tienes ahí.")
        if (a == null) {
            Pick("Moneda", Currency.entries.map { Option(it, it.label) }, form.currency, { v -> model.edit { copy(currency = v) } }, "currency")
            AmountEntry("Saldo inicial", form.balance, { v -> model.edit { copy(balance = v) } }, "amount", help = "Con signo menos si debes.", error = state.said(read.balanceError), signed = true, large = true)
            DateEntry("Saldo a la fecha", form.date, { v -> model.edit { copy(date = v) } }, "date")
        }
        if (form.currency == Currency.COP) Check("Cobra 4x1000", form.chargesGmf, Modifier.testTag("gmf")) { v -> model.edit { copy(chargesGmf = v) } }
        if (a != null) Buttons {
            if (!a.archived) Action("Corregir saldo inicial", Modifier.testTag("fix-opening"), enabled = enabled) { model.fixOpening(a) }
            Action(if (a.archived) "Reactivar cuenta" else "Archivar cuenta", Modifier.testTag("archive"), Look.Quiet, enabled) { model.archive(a) }
        }
    }
}
