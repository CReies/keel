package io.creies.keel.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.creies.keel.core.network.json
import kotlinx.serialization.builtins.ListSerializer

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("without a navigator") }

class Navigator(places: List<Place> = listOf(Place.Accounts)) {
    var places by mutableStateOf(places)
        private set
    val here get() = places.last()

    /** The one open and those under it. */
    val entries get() = places.indices.map { places.take(it + 1).entry() }.toSet()
    val canGoBack get() = places.size > 1

    fun open(p: Place) {
        places = places + p
    }

    /** The one open, with something changed. */
    fun replace(p: Place) {
        places = places.dropLast(1) + p
    }

    fun back() {
        if (canGoBack) places = places.dropLast(1)
    }

    /** Only if it is still open: saving may end after going back. */
    fun leave(p: Place) {
        if (here == p) back()
    }

    /** From the bar: there is nothing under it but the first screen. */
    fun tab(p: Place) {
        places = if (p == Place.Accounts) listOf(p) else listOf(Place.Accounts, p)
    }

    companion object {
        private val list = ListSerializer(Place.serializer())
        val saver = Saver<Navigator, String>(
            save = { json.encodeToString(list, it.places) },
            restore = { text -> runCatching { Navigator(json.decodeFromString(list, text)) }.getOrNull() },
        )
    }
}

/** What the open screen is remembered by: what was typed or scrolled in it comes back only to it. */
fun List<Place>.entry() = "$size ${last()::class.simpleName} ${last().opening}"
