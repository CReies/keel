package io.creies.keel.budgets.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.creies.keel.accounts.domain.currenciesOf
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.categories.domain.inOrder
import io.creies.keel.categories.ui.categoryOptions
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.label
import io.creies.keel.core.format.monthName
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel

@Composable
fun EditBudgetScreen(place: Place.EditBudget) {
    val navigator = LocalNavigator.current
    val accounts by LocalSession.current.accounts.collectAsState(null)
    val model = screenModel { draft -> EditBudgetViewModel(place, budgets.months, categories.all, tools, draft, budgets::set) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    val form = state.form
    val read = state.read
    FormPage(
        if (model.isNew) tr("Agregar presupuesto") else tr("Presupuesto de {name}", "name" to read.name), tr("Guardar presupuesto"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && !read.isReady, isOffline = !state.isOnline,
    ) {
        if (model.isNew) {
            val spending = inOrder(read.categories.filter { it.kind == CategoryKind.Expense && !it.system && !it.archived })
            Pick(tr("Categoría"), listOf(Option<String?>(null, tr("Elige…"))) + categoryOptions(spending), form.category, { v -> model.edit { copy(category = v) } }, "category", error = state.said(read.categoryError))
            val currencies = currenciesOf(accounts.orEmpty())
            if (currencies.size > 1) Pick(tr("Moneda"), currencies.map { Option(it, it.label) }, form.currency, { v -> model.edit { copy(currency = v) } }, "currency")
        }
        AmountEntry(
            tr("Al mes en {inWords}", "inWords" to form.currency.inWords), form.amount, { v -> model.edit { copy(amount = v) } }, "amount", large = true, error = state.said(read.amountError),
            help = if (read.average > 0) tr("Gastas en promedio {amount} al mes.", "amount" to said(read.average, form.currency)) else null,
            currency = form.currency,
        )
        if (read.average > 0 && read.value == null) Action(tr("Usar el promedio"), Modifier.testTag("use-average"), onClick = model::useAverage)
        Muted(tr("Vale desde {month}. Los meses anteriores no cambian.", "month" to monthName(place.month)))
        if (!model.isNew) Action(tr("Quitar desde {month}", "month" to monthName(place.month)), Modifier.testTag("remove-budget"), Look.Danger, !state.attempt.busy && state.isOnline, model::remove)
    }
}
