package io.creies.keel.schedules

import io.creies.keel.navigation.Place
import io.creies.keel.schedules.ui.EditScheduleViewModel
import io.creies.keel.session.FakeTools
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class ScheduleViewModelsTest {
    @get:Rule val fake = FakeTools()

    private fun open(draft: String?) = EditScheduleViewModel(
        Place.EditSchedule("schedule", true, 1), MutableStateFlow(null), MutableStateFlow(null), MutableStateFlow(null),
        MutableStateFlow(null), fake.tools, draft,
    ) { _, _, _, _ -> error("no accounts yet") }

    @Test
    fun fieldsSurviveAnInterruptedScheduleBeforeTheAccountsArrive() {
        val model = open(null)
        model.edit { copy(name = "Servicio") }
        model.edit { copy(amount = "20000") }
        model.save()
        val state = open(model.draft()).state.value
        assertFalse(state.read.loaded)
        assertEquals("Servicio", state.form.name)
        assertEquals("20000", state.form.amount)
        assertEquals(0, fake.synced)
    }
}
