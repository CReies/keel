package io.creies.keel.budgets.ui

import io.creies.keel.budgets.domain.BudgetInput
import io.creies.keel.budgets.domain.BudgetMonth
import io.creies.keel.budgets.domain.averageOf
import io.creies.keel.categories.domain.Category
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.FormModel
import io.creies.keel.session.form.Tools
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Serializable
data class BudgetForm(val category: String?, val currency: Currency, val amount: String = "")

class BudgetReading(form: BudgetForm, val categories: List<Category>, month: BudgetMonth?) {
    val value = parseAmount(form.amount)?.takeIf { it > 0 }
    val name = categories.find { it.id == form.category }?.name.orEmpty()
    /** What the category costs a month. */
    val average = form.category?.let { averageOf(it, form.currency, month?.averages.orEmpty(), categories) } ?: 0
    val categoryError = tr("Elige una categoría.").takeIf { form.category == null }
    val amountError = tr("Escribe cuánto quieres gastar.").takeIf { value == null }
    val isReady = categoryError == null && amountError == null
}

class EditBudgetViewModel(
    private val place: Place.EditBudget, private val months: StateFlow<Map<String, BudgetMonth>>, private val categories: StateFlow<List<Category>?>, tools: Tools, draft: String?,
    private val set: suspend (month: String, BudgetInput) -> Unit,
) : FormModel<BudgetForm, BudgetReading>(
    tools, BudgetForm.serializer(), draft, { BudgetForm(place.category, place.currency, limitOf(place, months.value[place.month])?.let(::toInput).orEmpty()) },
) {
    /** Whether it already had one when it was opened. */
    val isNew = limitOf(place, months.value[place.month]) == null

    init {
        follow(months, categories)
    }

    override fun read(form: BudgetForm) = BudgetReading(form, categories.value.orEmpty(), months.value[place.month])

    /** One tap away from what it really costs. */
    fun useAverage() {
        val average = state.value.read.average
        edit { copy(amount = toInput((average + 50) / 100 * 100)) }
    }

    fun save() = state.value.read.let { send(it.isReady, it.value, tr("Presupuesto guardado")) }

    fun remove() = send(isReady = true, limit = null, tr("Presupuesto quitado"))

    private fun send(isReady: Boolean, limit: Long?, notice: String) {
        val form = state.value.form
        submit.save(isReady) {
            set(place.month, BudgetInput(form.category!!, form.currency, place.month, limit))
            notices.say(notice)
        }
    }
}

private fun limitOf(place: Place.EditBudget, month: BudgetMonth?): Long? =
    month?.currencies?.find { it.currency == place.currency }?.lines?.find { it.categoryId == place.category }?.limit
