package io.creies.keel.bank

import io.creies.keel.api.TransactionInput
import io.creies.keel.shared.newId
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** A notification of a bank that waits for the user. It is understood each time it is shown: a better reader also helps the old ones. */
@Serializable
data class Notice(
    /** The one Android gave it, with its moment: seeing it again does not repeat it. */
    val id: String,
    /** Of the future transaction: confirming it twice saves it once. */
    val transaction: String,
    val app: BankApp,
    val title: String,
    val text: String,
    /** In milliseconds. */
    val at: Long,
    /** Recorded or dismissed. It is remembered for a while, or it would come back while the bank keeps it on the screen. */
    val done: Boolean = false,
) {
    fun read(): Told = readNotice(app, title, text)
}

/** What the user chose for a place the last time. */
@Serializable
data class Known(val description: String, val category: String? = null)

@Serializable
data class Desk(
    val notices: List<Notice> = emptyList(),
    /** By how the bank writes the place. */
    val places: Map<String, Known> = emptyMap(),
    /** The account of each product. */
    val accounts: Map<String, String> = emptyMap(),
)

/** The bank changes the text of the same notification, or posts it again, right after. */
private const val AGAIN = 60_000L
private const val KEPT = 30 * 86_400_000L
private const val MOST = 200

fun placeKey(place: String) = place.trim().lowercase()

/** What the notifications of the banks say, until the user confirms or dismisses it. It never leaves the phone. */
class Inbox(private val read: () -> Desk?, private val write: (Desk) -> Unit) {
    private val state = MutableStateFlow<Desk?>(null)

    /** `null` until it is loaded. */
    val desk: StateFlow<Desk?> = state

    @Synchronized
    fun load(): Desk = state.value ?: (read() ?: Desk()).also { state.value = it }

    @Synchronized
    private fun change(f: (Desk) -> Desk) {
        val before = load()
        val after = f(before)
        if (after == before) return
        write(after)
        state.value = after
    }

    /** Answers only if it is new and it matters. */
    @Synchronized
    fun add(key: String, app: BankApp, title: String, text: String, at: Long): Notice? {
        if (readNotice(app, title, text) == Told.Nothing) return null
        val id = "$key $at"
        val list = load().notices
        if (list.any { it.id == id || (it.id.substringBeforeLast(' ') == key && it.title == title && it.text == text && abs(it.at - at) < AGAIN) }) return null
        val new = Notice(id, newId(), app, title, text, at)
        change { d -> d.copy(notices = (d.notices.filter { !it.done || at - it.at < KEPT } + new).takeLast(MOST)) }
        return new
    }

    fun dismiss(id: String) = change { d -> d.copy(notices = d.notices.map { if (it.id == id) it.copy(done = true) else it }) }

    /** It comes back as another transaction: Keel does not save again an identifier that was deleted. */
    fun reopen(id: String) = change { d -> d.copy(notices = d.notices.map { if (it.id == id) it.copy(done = false, transaction = newId()) else it }) }

    /** Recorded: next time, the same place and product bring what was chosen now. */
    fun settle(id: String, saved: TransactionInput) {
        dismiss(id)
        val moved = load().notices.find { it.id == id }?.read() as? Told.Moved ?: return
        val m = moved.movement
        change { d ->
            d.copy(
                places = if (m.place.isEmpty() || saved.splits.isNotEmpty()) d.places else d.places + (placeKey(m.place) to Known(saved.description, saved.categoryId)),
                accounts = if (saved.kind == m.kind) d.accounts + (m.source to saved.accountId) else d.accounts,
            )
        }
    }

    @Synchronized
    fun forget() {
        state.value = Desk()
    }
}
