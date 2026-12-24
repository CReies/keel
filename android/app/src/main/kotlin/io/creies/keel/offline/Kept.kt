package io.creies.keel.offline

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.KSerializer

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

    fun forget() = synchronized(this) {
        generation++
        state.value = null
    }
}
