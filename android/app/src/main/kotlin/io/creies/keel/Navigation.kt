package io.creies.keel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import io.creies.keel.api.Currency
import io.creies.keel.api.Filter
import io.creies.keel.api.json
import io.creies.keel.panel.Period
import io.creies.keel.transactions.Form
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** Each screen, with what it needs to open again if the phone closes the app. */
@Serializable
sealed interface Place {
    @Serializable
    data object Accounts : Place

    @Serializable
    data class AccountPage(val id: String) : Place

    @Serializable
    data class Movements(val filter: Filter = Filter()) : Place

    @Serializable
    data class Panel(val period: Period = Period.monthOf()) : Place

    /** What was spent inside a main category. */
    @Serializable
    data class CategoryPage(val period: Period, val currency: Currency, val id: String) : Place

    @Serializable
    data class Banker(val conversation: String? = null, /** The one of the bank to be explained. */ val notice: String? = null) : Place

    @Serializable
    data object Settings : Place

    /** What the banks notified, still to be reviewed. */
    @Serializable
    data object Notices : Place

    /** What Keel learned about them. */
    @Serializable
    data object Learned : Place

    /** `openedAt` is on the clock that starts with the phone, to measure how long it takes. */
    @Serializable
    data class Record(val form: Form, val openedAt: Long) : Place
}

fun <T> jsonSaver(type: KSerializer<T>) = Saver<T, String>(
    save = { json.encodeToString(type, it) },
    restore = { text -> runCatching { json.decodeFromString(type, text) }.getOrNull() },
)

class Navigator(places: List<Place> = listOf(Place.Accounts)) {
    var places by mutableStateOf(places)
        private set
    val here get() = places.last()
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
