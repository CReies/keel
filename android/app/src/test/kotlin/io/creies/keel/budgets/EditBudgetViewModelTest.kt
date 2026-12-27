package io.creies.keel.budgets

import io.creies.keel.budgets.domain.AverageExpense
import io.creies.keel.budgets.domain.BudgetInput
import io.creies.keel.budgets.domain.BudgetLine
import io.creies.keel.budgets.domain.BudgetMonth
import io.creies.keel.budgets.domain.CurrencyBudget
import io.creies.keel.budgets.ui.EditBudgetViewModel
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.core.format.Currency
import io.creies.keel.navigation.Place
import io.creies.keel.panel.domain.DateRange
import io.creies.keel.session.FakeTools
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private const val MONTH = "2027-03-01"

class EditBudgetViewModelTest {
    @get:Rule
    val fake = FakeTools()
    private val categories = MutableStateFlow<List<Category>?>(listOf(Category("c", "Food", CategoryKind.Expense, null, archived = false, system = false)))
    private val months = MutableStateFlow(
        mapOf(
            MONTH to BudgetMonth(
                DateRange(MONTH, "2027-03-31"), daysLeft = 3, currencies = listOf(CurrencyBudget(Currency.COP, limit = 200_00, spent = 0, outside = 0, lines = listOf(BudgetLine("c", 200_00, 0, false)))),
                averages = listOf(AverageExpense(Currency.COP, "c", 123_40)),
            ),
        ),
    )
    private val sent = mutableListOf<BudgetInput>()

    private fun open(category: String?, currency: Currency = Currency.COP) =
        EditBudgetViewModel(Place.EditBudget(MONTH, category, currency, 0), months, categories, fake.tools, null) { _, d -> sent += d }

    @Test
    fun `the one there was can be changed or taken away`() {
        val model = open("c")
        assertFalse(model.isNew)
        assertEquals("200", model.state.value.form.amount)
        // It is still the one that was opened, although it is no longer there.
        months.value = emptyMap()
        assertFalse(model.isNew)
        model.edit { copy(amount = "300") }
        model.save()
        model.remove()
        assertEquals(listOf(300_00L, null), sent.map { it.amount })
        assertEquals(listOf("Presupuesto guardado", "Presupuesto quitado"), fake.said)
    }

    @Test
    fun `a new one needs a category and an amount, which can be the average`() {
        val model = open(null)
        assertTrue(model.isNew)
        model.save()
        model.edit { copy(category = "c") }
        model.useAverage()
        model.save()
        assertEquals(listOf(BudgetInput("c", Currency.COP, MONTH, 123_00)), sent)
    }
}
