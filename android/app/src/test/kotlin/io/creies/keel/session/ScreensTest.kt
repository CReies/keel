package io.creies.keel.session

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.creies.keel.navigation.Navigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.entry
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.screen.Screens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private class Model : ScreenModel() {
    var hasEnded = false

    override fun onCleared() {
        hasEnded = true
    }
}

class ScreensTest {
    private fun modelIn(store: ViewModelStore) = ViewModelProvider.create(store, viewModelFactory { initializer { Model() } })[Model::class]

    @Test
    fun `a screen keeps its model while it is open`() {
        val screens = Screens()
        val navigator = Navigator()
        navigator.open(Place.Categories)
        val below = modelIn(screens.of(navigator.places.entry()))
        navigator.open(Place.Backups)
        val above = modelIn(screens.of(navigator.places.entry()))
        screens.keepOnly(navigator.entries)
        assertFalse(below.hasEnded || above.hasEnded)

        navigator.back()
        screens.keepOnly(navigator.entries)
        assertTrue(above.hasEnded)
        assertSame(below, modelIn(screens.of(navigator.places.entry())))

        // From the bar: also those that were under it.
        navigator.open(Place.Backups)
        navigator.tab(Place.Settings)
        screens.keepOnly(navigator.entries)
        assertTrue(below.hasEnded)
    }

    @Test
    fun `nothing stays when the session ends`() {
        val screens = Screens()
        val model = modelIn(screens.of("one"))
        screens.clear()
        assertTrue(model.hasEnded)
        assertNotSame(screens.of("one"), screens.of("one"))
        assertEquals(null, model.draft())
    }
}
