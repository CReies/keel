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

    /** The limits of the cards and what they charge. */
    @Serializable
    data object Cards : Place

    @Serializable
    data class CardPage(val id: String) : Place

    @Serializable
    data class Configure(val card: String, val openedAt: Long) : Place

    /** What repeats: subscriptions, bills, the salary. */
    @Serializable
    data object Schedules : Place

    @Serializable
    data class SchedulePage(val id: String) : Place

    /** `due` is the date being answered, even if it was paid another day. */
    @Serializable
    data class Confirm(val schedule: String, val due: String, val openedAt: Long) : Place

    @Serializable
    data class NewPrice(val schedule: String, val openedAt: Long) : Place

    /** `id` is the one it is born with, so saving it twice does not repeat it. */
    @Serializable
    data class EditSchedule(val id: String, val isNew: Boolean, val openedAt: Long) : Place

    @Serializable
    data object Calendar : Place
}

/** Something to fill in: it covers the bar, and opening it again starts over. */
val Place.isForm get() = opening != null

/** Tells apart two of the same kind. */
val Place.opening: String?
    get() = when (this) {
        is Place.Record -> form.id
        is Place.Configure -> "$openedAt"
        is Place.Confirm -> "$openedAt"
        is Place.NewPrice -> "$openedAt"
        is Place.EditSchedule -> "$openedAt"
        else -> null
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
