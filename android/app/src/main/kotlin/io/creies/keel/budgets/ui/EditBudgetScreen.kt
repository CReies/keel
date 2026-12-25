package io.creies.keel.budgets.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.creies.keel.accounts.domain.currenciesOf
import io.creies.keel.budgets.domain.BudgetInput
import io.creies.keel.budgets.domain.averageOf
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
import io.creies.keel.core.format.monthName
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving

@Composable
fun EditBudgetScreen(place: Place.EditBudget) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val months by session.budgets.months.collectAsState()
    val categories by session.categories.all.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val b = months[place.month]
    val line = remember { b?.currencies?.find { it.currency == place.currency }?.lines?.find { it.categoryId == place.category } }
    var category by rememberSaveable { mutableStateOf(place.category) }
    var currency by rememberSaveable { mutableStateOf(place.currency) }
    var amount by rememberSaveable { mutableStateOf(line?.let { toInput(it.limit) }.orEmpty()) }
    val value = parseAmount(amount)?.takeIf { it > 0 }
    val name = categories?.find { it.id == category }?.name.orEmpty()
    val average = category?.let { averageOf(it, currency, b?.averages.orEmpty(), categories.orEmpty()) } ?: 0
    val isReady = value != null && category != null
    suspend fun send(limit: Long?) {
        val month = session.client.budgets.budget(BudgetInput(category!!, currency, place.month, limit))
        session.budgets.saw(place.month, month)
        session.notices.say(if (limit == null) "Presupuesto quitado" else "Presupuesto guardado")
    }
    FormPage(
        if (line == null) "Agregar presupuesto" else "Presupuesto de $name", "Guardar presupuesto", navigator::back,
        { saving.save(isReady, { navigator.leave(place) }) { send(value) } },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        if (line == null) {
            val spending = inOrder(categories.orEmpty().filter { it.kind == CategoryKind.Expense && !it.system && !it.archived })
            Pick("Categoría", listOf(Option<String?>(null, "Elige…")) + categoryOptions(spending), category, { category = it }, "category", error = saving.said("Elige una categoría.".takeIf { category == null }))
            val currencies = currenciesOf(accounts.orEmpty())
            if (currencies.size > 1) Pick("Moneda", currencies.map { Option(it, it.label) }, currency, { currency = it }, "currency")
        }
        AmountEntry(
            "Al mes en ${currency.label.lowercase()}", amount, { amount = it }, "amount", large = true, error = saving.said("Escribe cuánto quieres gastar.".takeIf { value == null }),
            help = if (average > 0) "Gastas en promedio ${said(average, currency)} al mes." else null,
        )
        // One tap away from what it really costs.
        if (average > 0 && value == null) Action("Usar el promedio", Modifier.testTag("use-average")) { amount = toInput((average + 50) / 100 * 100) }
        Muted("Vale desde ${monthName(place.month)}. Los meses anteriores no cambian.")
        if (line != null) Action("Quitar desde ${monthName(place.month)}", Modifier.testTag("remove-budget"), Look.Danger, !saving.busy && connection.online) {
            saving.save(isReady = true, { navigator.leave(place) }) { send(null) }
        }
    }
}
