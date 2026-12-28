package io.creies.keel.region.data

import io.creies.keel.core.format.COLOMBIA
import io.creies.keel.core.format.Region
import io.creies.keel.core.format.RegionView
import io.creies.keel.core.format.here
import io.creies.keel.region.domain.RegionOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where whoever is in keeps their accounts: as this phone remembers it and, once it answers, as Keel has it. */
class Regions(kept: RegionView?, private val keep: (RegionView) -> Unit, private val api: RegionApi) {
    /** Without anything kept, the amounts wait for the answer. */
    @Volatile
    var isKnown = kept != null
        private set

    private val choices = MutableStateFlow<RegionOptions?>(null)
    val options: StateFlow<RegionOptions?> = choices

    // What was asked before a change must not undo it.
    private val asking = Mutex()

    @Volatile
    private var isClosed = false

    init {
        here = kept ?: COLOMBIA
    }

    suspend fun refresh() = asking.withLock { settle(api.region()) }

    suspend fun save(r: Region) = asking.withLock { settle(api.save(r)) }

    /** They do not change while the app is open. */
    suspend fun askOptions() {
        if (choices.value == null) choices.value = api.options()
    }

    @Synchronized
    private fun settle(v: RegionView) {
        if (isClosed) return
        isKnown = true
        keep(v)
        here = v
    }

    /** An answer on its way is not for whoever gets in next. */
    @Synchronized
    fun close() {
        isClosed = true
    }
}
