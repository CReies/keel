package io.creies.keel.cards

import io.creies.keel.cards.domain.StatementInput
import io.creies.keel.cards.ui.ConfigureViewModel
import io.creies.keel.cards.ui.StatementViewModel
import io.creies.keel.session.FakeTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CardViewModelsTest {
    @get:Rule val fake = FakeTools()

    @Test
    fun incompleteSettingsKeepTheDraftWithoutSending() {
        val model = ConfigureViewModel(null, fake.tools, null) { error("missing limit and payment") }
        model.edit { copy(cutoff = "25") }
        model.save()
        assertTrue(model.state.value.attempt.submitted)
        assertFalse(model.state.value.read.isReady)
        val restored = ConfigureViewModel(null, fake.tools, model.draft()) {}
        assertEquals("25", restored.state.value.form.cutoff)
        assertEquals(0, fake.synced)
    }

    @Test
    fun anUnreadableStatementCannotRemoveTheRealOne() {
        val sent = mutableListOf<StatementInput?>()
        val model = StatementViewModel(fake.tools) { sent += it }
        fake.watch(model.submit)
        model.save(null)
        assertTrue(sent.isEmpty())
        val input = StatementInput("2026-08-18", 100, 200, 0, 0)
        model.save(input)
        model.remove()
        assertEquals(listOf(input, null), sent)
        assertEquals(listOf("Refused", "Saved", "Saved"), fake.ends)
    }
}
