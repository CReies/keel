package io.creies.keel.core.database

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Something of Keel that is also kept here, to show it at once and without a connection. */
class Kept<T>(private val store: Store, private val key: String, private val type: KSerializer<T>, private val ask: suspend () -> T) {
    private val state = MutableStateFlow<T?>(null)
    val value: StateFlow<T?> = state

    // Logging out forgets everything: an answer on its way must not come back.
    private var generation = 0

    /** Shows what was kept, unless Keel already answered. Answers when it was asked. */
    fun restore(): Long {
        if (state.value != null) return 0
        val born = synchronized(this) { generation }
        val (data, at) = store.read(key, type) ?: return 0
        synchronized(this) { if (born == generation) state.compareAndSet(null, data) }
        return at
    }

    suspend fun refresh(): Long {
        val born = synchronized(this) { generation }
        val data = ask()
        val at = System.currentTimeMillis()
        synchronized(this) {
            if (born != generation) return 0
            state.value = data
            store.write(key, type, data, at)
        }
        return at
    }

    /** What Keel answered when something was changed is seen at once, without asking again. */
    fun change(f: (T) -> T) = synchronized(this) {
        val data = f(state.value ?: return@synchronized)
        state.value = data
        store.write(key, type, data, System.currentTimeMillis())
    }

    fun forget() = synchronized(this) {
        generation++
        state.value = null
    }
}

/**
 * Several of the same kind, each asked on its own: the detail of every card, or the months of the calendar.
 * Those that do not last are only here while the app is open.
 */
class KeptEach<T>(
    private val store: Store, private val key: String, type: KSerializer<T>,
    private val lasts: (String) -> Boolean = { true }, private val ask: suspend (String) -> T,
) {
    private val whole = MapSerializer(String.serializer(), type)
    private val state = MutableStateFlow<Map<String, T>>(emptyMap())
    val value: StateFlow<Map<String, T>> = state
    private var generation = 0

    fun restore() {
        val born = synchronized(this) { generation }
        val data = store.read(key, whole)?.first ?: return
        // What Keel already answered is newer.
        synchronized(this) { if (born == generation) state.value = data + state.value }
    }

    suspend fun refresh(id: String) {
        val born = synchronized(this) { generation }
        val data = ask(id)
        synchronized(this) { if (born == generation) save(state.value + (id to data)) }
    }

    fun put(id: String, data: T) = synchronized(this) { save(state.value + (id to data)) }

    fun change(f: (T) -> T) = synchronized(this) { save(state.value.mapValues { f(it.value) }) }

    /** Forgets those that are no longer needed. */
    fun keepOnly(wanted: (String) -> Boolean) = synchronized(this) {
        if (!state.value.keys.all(wanted)) save(state.value.filterKeys(wanted))
    }

    private fun save(data: Map<String, T>) {
        if (data == state.value) return
        state.value = data
        store.write(key, whole, data.filterKeys(lasts), System.currentTimeMillis())
    }

    fun forget() = synchronized(this) {
        generation++
        state.value = emptyMap()
    }
}
