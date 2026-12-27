package io.creies.keel.look.data

import io.creies.keel.look.domain.LookPiece
import io.creies.keel.look.domain.LookPieceChange
import io.creies.keel.look.domain.LookState
import io.creies.keel.look.domain.change
import io.creies.keel.look.domain.pending
import io.creies.keel.look.domain.receive
import io.creies.keel.look.domain.toSend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** How whoever is in wants Keel to look. It changes at once, and it is sent when it can be. */
class Wardrobe(start: LookState, private val keep: (LookState) -> Unit, private val ask: suspend (List<LookPieceChange>) -> Map<String, LookPiece>) {
    private val state = MutableStateFlow(start)
    val look: StateFlow<LookState> = state
    val isWaiting get() = state.value.pending.isNotEmpty()

    @Synchronized
    private fun update(f: (LookState) -> LookState) {
        val next = f(state.value)
        if (next == state.value) return
        state.value = next
        keep(next)
    }

    fun change(pieces: Map<String, LookPiece?>, now: Long = System.currentTimeMillis()) = update { it.change(pieces, now) }

    /** Turned on again, of each piece stays the most recent change, from here or from another device. */
    fun follow(sync: Boolean) = update { it.copy(sync = sync) }

    private val asking = Mutex()
    suspend fun sync(now: () -> Long = System::currentTimeMillis) = asking.withLock {
        val sent = state.value
        if (!sent.sync) return@withLock
        val theirs = ask(sent.toSend(now()))
        update { it.receive(sent, theirs) }
    }
}
