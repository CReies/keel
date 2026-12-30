package io.creies.keel.transactions.ui

import androidx.compose.runtime.Immutable
import io.creies.keel.core.network.ApiError
import io.creies.keel.session.form.PageModel
import io.creies.keel.session.form.Tools
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.TransactionPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update

const val MORE = "more"

/** While typing in the search box. */
private const val PAUSE = 300L

@Immutable
data class Found(val page: TransactionPage? = null, val error: String? = null)

/** Looks for a transaction among those already recorded. */
class PickerViewModel(tools: Tools, private val ask: suspend (Filter, before: String?) -> TransactionPage) : PageModel(tools) {
    private val current = MutableStateFlow(Found())
    val found: StateFlow<Found> = current
    private val tries = MutableStateFlow(0)

    /** While that is what is looked for. */
    suspend fun look(filter: Filter): Unit = tries.collectLatest {
        if (current.value.page != null) delay(PAUSE)
        try {
            current.value = Found(ask(filter, null))
        } catch (e: ApiError) {
            current.update { it.copy(error = e.message) }
        }
    }

    fun retry() = tries.update { it + 1 }

    fun more(filter: Filter, next: String) = tasks.run(MORE) {
        val more = ask(filter, next)
        current.update { f ->
            val now = f.page
            if (now?.next == next) f.copy(page = TransactionPage(now.transactions + more.transactions, more.next)) else f
        }
    }

    /** It is no longer on the screen: the next time it starts over. */
    fun forget() {
        current.value = Found()
    }
}
