package io.creies.keel.panel

import io.creies.keel.panel.domain.DateRange
import io.creies.keel.panel.domain.Period
import io.creies.keel.panel.domain.Summary
import io.creies.keel.panel.ui.PanelState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelStateTest {
    @Test
    fun theMonthIsOnlyAPlaceholderForTheYearStartingThatDay() {
        val month = Period("2026-01-01")
        val year = month.copy(isYear = true)
        val dates = DateRange(month.from, month.to)
        val january = Summary(month.to, dates, dates, emptyList())
        val annual = january.copy(period = dates.copy(to = year.to))
        val waiting = PanelState().display(month, january, emptyMap()).display(year, january, emptyMap())
        assertTrue(waiting.shown!!.isOld)
        assertSame(january, waiting.shown!!.summary)
        val loaded = waiting.display(year, january, mapOf(year to annual))
        assertFalse(loaded.shown!!.isOld)
        assertSame(annual, loaded.shown!!.summary)
    }
}
