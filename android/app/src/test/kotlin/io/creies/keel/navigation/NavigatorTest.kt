package io.creies.keel.navigation

import io.creies.keel.core.format.Currency
import io.creies.keel.panel.domain.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NavigatorTest {
    private fun entry(vararg places: Place) = listOf(Place.Accounts, *places).entry()

    @Test
    fun `what was typed for one is not in another`() {
        val pages = listOf<(String) -> Place>(
            Place::AccountPage, Place::Reconcile, Place::UserPage, Place::CardPage, Place::SchedulePage, Place::GoalPage,
            Place::LoanPage, Place::InvestmentPage, Place::CdtPage, Place::AssetPage, { Place.CategoryPage(Period.monthOf(), Currency.COP, it) },
        )
        for (page in pages) {
            assertNotEquals(entry(page("one")), entry(page("other")))
            assertEquals(entry(page("one")), entry(page("one")))
        }
    }

    @Test
    fun `another month is the same screen`() {
        val (now, before) = Period.monthOf() to Period.monthOf("2020-01-15")
        assertNotEquals(now, before)
        assertEquals(entry(Place.Panel(now)), entry(Place.Panel(before)))
        assertEquals(entry(Place.Budgets("2020-01")), entry(Place.Budgets("2020-02")))
        assertEquals(entry(Place.CategoryPage(now, Currency.COP, "one")), entry(Place.CategoryPage(before, Currency.COP, "one")))
    }
}
