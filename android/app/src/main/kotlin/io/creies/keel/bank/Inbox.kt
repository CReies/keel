package io.creies.keel.bank

import io.creies.keel.core.format.newId
import io.creies.keel.transactions.domain.TransactionInput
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
    /** What was recorded. Empty if it was dismissed. */
    val saved: TransactionInput? = null,
    /** Where it is being explained to the Banker. */
    val conversation: String? = null,
) {
    fun read(): Told = readNotice(app, title, text)
    val movement get() = (read() as? Told.Moved)?.movement
}

@Serializable
data class Desk(val notices: List<Notice> = emptyList(), val memory: Memory = Memory(), val unsent: MemoryChange = MemoryChange())

/** The bank changes the text of the same notification, or posts it again, right after. */
private const val AGAIN = 60_000L
private const val KEPT = 30 * 86_400_000L
private const val MOST = 200

/** What the notifications of the banks say, until the user confirms, explains or dismisses it, and what was learned from that. */
class Inbox(private val read: () -> Desk?, private val write: (Desk) -> Unit) {
    private val state = MutableStateFlow<Desk?>(null)

    // Logging out forgets everything: an answer on its way must not come back.
    private var generation = 0

    /** `null` until it is loaded. */
    val desk: StateFlow<Desk?> = state

    @Synchronized
    fun load(): Desk = state.value ?: (read() ?: Desk()).also { state.value = it }

    fun find(id: String): Notice? = load().notices.find { it.id == id }

    @Synchronized
    private fun change(f: (Desk) -> Desk) {
        val before = load()
        val after = f(before)
        if (after == before) return
        write(after)
        state.value = after
    }

    private fun changeOne(id: String, f: (Notice) -> Notice) = change { d -> d.copy(notices = d.notices.map { if (it.id == id) f(it) else it }) }

    private fun learn(c: MemoryChange) = change { d -> d.copy(memory = c.on(d.memory), unsent = d.unsent.then(c)) }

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

    fun dismiss(id: String) = changeOne(id) { it.copy(done = true, saved = null) }

    fun link(id: String, conversation: String?) = changeOne(id) { it.copy(conversation = conversation) }

    /**
     * It is to be reviewed again. If it had been recorded, what was learned from it is forgotten: it was wrong.
     * It comes back as another transaction, since Keel does not save again an identifier that was deleted.
     */
    @Synchronized
    fun reopen(id: String) {
        val n = find(id) ?: return
        val m = n.movement
        if (n.saved != null && m != null) load().memory.of(m)?.let { forget(it) }
        changeOne(id) { it.copy(done = false, saved = null, transaction = newId()) }
    }

    /** Recorded. Answers what was learned for the next ones, if anything. */
    @Synchronized
    fun settle(id: String, saved: TransactionInput): Concept? {
        changeOne(id) { it.copy(done = true, saved = saved) }
        val m = find(id)?.movement ?: return null
        // A payment that turned out to be a transfer says nothing about the next one.
        if (saved.kind != m.kind) return null
        val place = placeKey(m.place)
        val concept = if (place.isEmpty() || m.refund || saved.amount < 0 || saved.splits.isNotEmpty()) null
        else Concept(place, m.kind, saved.description, saved.categoryId, load().memory.of(m)?.automatic ?: true)
        learn(MemoryChange(listOfNotNull(concept), products = listOf(Product(m.source, saved.accountId))))
        return concept
    }

    fun setAutomatic(c: Concept, automatic: Boolean) = learn(MemoryChange(listOf(c.copy(automatic = automatic))))

    fun forget(c: Concept) = learn(MemoryChange(forgotten = listOf(c.key)))

    /** Tells Keel what was learned here and takes what it knows, also from another phone. */
    suspend fun sync(send: suspend (MemoryChange) -> Memory) {
        val (born, sent) = synchronized(this) { generation to load().unsent }
        val answer = send(sent)
        synchronized(this) {
            if (born != generation) return
            change { d ->
                val rest = d.unsent.without(sent)
                d.copy(memory = rest.on(answer), unsent = rest)
            }
        }
    }

    @Synchronized
    fun forgetAll() {
        generation++
        state.value = Desk()
    }
}
