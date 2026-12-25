package io.creies.keel.goals.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.categories.domain.inOrder
import io.creies.keel.categories.ui.categoryOptions
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.goals.domain.Purchase
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.ui.MovementPicker

private enum class How(val label: String) { New("Registrar la compra"), Existing("Ya la registré"), None("Sin compra") }

/** Ends a goal, with what was bought or without buying anything. */
@Composable
fun CloseGoalScreen(place: Place.CloseGoal) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val g = goalOf(place.id, "Terminar objetivo") ?: return
    val accounts by session.accounts.collectAsState(null)
    val categories by session.categories.all.collectAsState()
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    // Repeating it does not record the purchase twice.
    val id = rememberSaveable { newId() }
    var how by rememberSaveable { mutableStateOf(How.New) }
    var amount by rememberSaveable { mutableStateOf(toInput(g.saved)) }
    var date by rememberSaveable { mutableStateOf(today()) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var movement by rememberSaveable { mutableStateOf<String?>(null) }
    val payable = accounts.orEmpty().filter { !it.archived && it.currency == g.currency && it.kind != AccountKind.Loan && it.kind != AccountKind.Investment }
    val from = payable.find { it.id == (chosen ?: g.places.firstOrNull()?.accountId) } ?: payable.firstOrNull()
    val value = parseAmount(amount)?.takeIf { it > 0 }
    val isReady = when (how) {
        How.New -> value != null && from != null
        How.Existing -> movement != null
        How.None -> true
    }
    FormPage(
        "Terminar ${g.name}", "Terminar objetivo", navigator::back,
        {
            saving.save(isReady, { navigator.leave(place) }) {
                val purchase = when (how) {
                    How.None -> null
                    How.Existing -> Purchase.Existing(movement!!)
                    How.New -> Purchase.New(TransactionInput(id, date, TransactionKind.Expense, from!!.id, amount = value!!, categoryId = category, description = g.name, chargesGmf = from.chargesGmf))
                }
                session.plans.saw(session.client.goals.closeGoal(g.id, date, purchase))
                session.notices.say("${g.name} terminado") {
                    session.plans.saw(session.client.goals.reopenGoal(g.id))
                    session.notices.say("Objetivo abierto de nuevo")
                }
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        Pick("¿Compraste algo con este ahorro?", How.entries.map { Option(it, it.label) }, how, { how = it }, "how")
        if (how == How.Existing) MovementPicker(TransactionKind.Expense, g.currency, movement, { movement = it.id }, saving.said("Elige la compra.".takeIf { movement == null }), cards = true)
        if (how == How.New) {
            AmountEntry("Costó", amount, { amount = it }, "amount", large = true, error = saving.said("Escribe cuánto costó.".takeIf { value == null }))
            Pick("Pagaste con", payable.map { Option<String?>(it.id, it.name) }, from?.id, { chosen = it }, "account", error = saving.said("Necesitas una cuenta en ${g.currency.label.lowercase()}.".takeIf { from == null }))
            val spending = inOrder(categories.orEmpty().filter { it.kind == CategoryKind.Expense && !it.system && !it.archived })
            Pick("Categoría", listOf(Option<String?>(null, "Sin categoría")) + categoryOptions(spending), category, { category = it }, "category")
        }
        if (how != How.Existing) DateEntry("Fecha", date, { date = it }, "date", last = today())
        Muted("Los ${said(g.saved, g.currency)} que tenía asignados quedan sin objetivo.")
    }
}
