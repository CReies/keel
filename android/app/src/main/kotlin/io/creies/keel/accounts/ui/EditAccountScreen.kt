package io.creies.keel.accounts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.accounts.domain.NewAccount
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
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.today
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.formOf

/** Creates an account or edits the one it receives. */
@Composable
fun EditAccountScreen(place: Place.EditAccount) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val a = if (place.isNew) null else accounts?.find { it.id == place.id }
    if (a == null && !place.isNew) {
        Header("Editar cuenta", onBack = navigator::back, close = true)
        return if (accounts == null) Loading() else Empty("Esa cuenta no existe.")
    }
    var name by rememberSaveable { mutableStateOf(a?.name.orEmpty()) }
    var kind by rememberSaveable { mutableStateOf(a?.kind ?: place.kind) }
    var currency by rememberSaveable { mutableStateOf(a?.currency ?: Currency.COP) }
    var chargesGmf by rememberSaveable { mutableStateOf(a?.chargesGmf ?: false) }
    var balance by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(today()) }
    val opening = if (balance.isEmpty()) 0L else parseAmount(balance)
    val nameError = "Escribe el nombre de la cuenta.".takeIf { name.isBlank() }
    val balanceError = "Ese monto no se puede leer.".takeIf { opening == null }
    val isReady = nameError == null && balanceError == null
    val enabled = !saving.busy && connection.online
    val gmf = chargesGmf && currency == Currency.COP
    FormPage(
        if (a == null) "Agregar cuenta" else "Editar cuenta", "Guardar cuenta", navigator::back,
        {
            saving.save(isReady, { navigator.leave(place) }) {
                if (a == null) session.client.accounts.addAccount(NewAccount(place.id, name.trim(), kind, currency, gmf, opening!!, date))
                else session.client.accounts.changeAccount(a, name.trim(), kind, gmf, a.archived)
                session.notices.say("Cuenta guardada")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        TextEntry("Nombre", name, { name = it }, "name", error = saving.said(nameError), limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Words))
        Labelled("Tipo") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // A loan is only created from the loans.
                AccountKind.entries.filter { it != AccountKind.Loan }.forEach { k -> Chip(k.label, k == kind, Modifier.testTag("kind-${k.name}")) { kind = k } }
            }
        }
        if (a == null) {
            Pick("Moneda", Currency.entries.map { Option(it, it.label) }, currency, { currency = it }, "currency")
            AmountEntry("Saldo inicial", balance, { balance = it }, "amount", help = "Con signo menos si debes.", error = saving.said(balanceError), signed = true, large = true)
            DateEntry("Saldo a la fecha", date, { date = it }, "date")
        }
        if (currency == Currency.COP) Check("Cobra 4x1000", chargesGmf, Modifier.testTag("gmf")) { chargesGmf = it }
        if (a != null) Buttons {
            if (!a.archived) Action("Corregir saldo inicial", Modifier.testTag("fix-opening"), enabled = enabled) {
                var found: Transaction? = null
                saving.save(isReady = true, { found?.let { navigator.replace(Place.Record(formOf(it), now())) } }) {
                    found = session.client.transactions.transactions(Filter(account = a.id, kind = TransactionKind.Opening), limit = 1).transactions.firstOrNull()
                    if (found == null) session.notices.say("Esta cuenta empezó en cero, sin saldo inicial.")
                }
            }
            Action(if (a.archived) "Reactivar cuenta" else "Archivar cuenta", Modifier.testTag("archive"), Look.Quiet, enabled) {
                saving.save(isReady, { navigator.leave(place) }) {
                    session.client.accounts.changeAccount(a, name.trim(), kind, gmf, !a.archived)
                    session.notices.say(if (a.archived) "Cuenta reactivada" else "Cuenta archivada")
                }
            }
        }
    }
}
