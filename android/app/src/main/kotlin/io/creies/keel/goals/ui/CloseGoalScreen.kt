package io.creies.keel.goals.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.goals.domain.How
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.ui.MovementPicker

/** Ends a goal, with what was bought or without buying anything. */
@Composable
fun CloseGoalScreen(place: Place.CloseGoal) {
    val navigator = LocalNavigator.current
    val g = goalOf(place.id, tr("Terminar objetivo")) ?: return
    val categories by LocalSession.current.categories.all.collectAsState()
    val model = screenModel { draft -> CloseGoalViewModel(g, goals.all, accounts, tools, draft, goals::close, goals::reopen) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    val form = state.form
    val read = state.read
    FormPage(
        tr("Terminar {name}", "name" to g.name), tr("Terminar objetivo"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && !read.isReady, isOffline = !state.isOnline,
    ) {
        Pick(tr("¿Compraste algo con este ahorro?"), How.entries.map { Option(it, it.label) }, form.how, { v -> model.edit { copy(how = v) } }, "how")
        if (form.how == How.Existing) MovementPicker(TransactionKind.Expense, g.currency, form.movement, { m -> model.edit { copy(movement = m.id) } }, state.said(read.movementError), cards = true)
        if (form.how == How.New) {
            AmountEntry(tr("Costó"), form.amount, { v -> model.edit { copy(amount = v) } }, "amount", large = true, error = state.said(read.amountError), currency = g.currency)
            Pick(tr("Pagaste con"), read.payable.map { Option<String?>(it.id, it.name) }, read.from?.id, { v -> model.edit { copy(account = v) } }, "account", error = state.said(read.accountError))
            val spending = inOrder(categories.orEmpty().filter { it.kind == CategoryKind.Expense && !it.system && !it.archived })
            Pick(tr("Categoría"), listOf(Option<String?>(null, tr("Sin categoría"))) + categoryOptions(spending), form.category, { v -> model.edit { copy(category = v) } }, "category")
        }
        if (form.how != How.Existing) DateEntry(tr("Fecha"), form.date, { v -> model.edit { copy(date = v) } }, "date", last = today())
        Muted(tr("Los {amount} que tenía asignados quedan sin objetivo.", "amount" to said(g.saved, g.currency)))
    }
}
