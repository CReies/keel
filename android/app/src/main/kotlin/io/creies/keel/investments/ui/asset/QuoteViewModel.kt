package io.creies.keel.investments.ui.asset

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.ApiError
import io.creies.keel.investments.domain.AssetPrice
import io.creies.keel.investments.domain.AssetQuote
import io.creies.keel.plugins.domain.Plugin
import io.creies.keel.plugins.domain.Plugins
import io.creies.keel.session.screen.ScreenModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** What the source answered to the code that is being tried. */
@Immutable
data class QuoteProbe(/** The plugins that bring prices. */ val sources: List<Plugin> = emptyList(), val busy: Boolean = false, val found: AssetPrice? = null, val error: String? = null)

/** The plugins that know a price, and whether a code is the right one. */
class QuoteViewModel(private val plugins: suspend () -> Plugins, private val ask: suspend (AssetQuote, Currency) -> AssetPrice) : ScreenModel() {
    private val current = MutableStateFlow(QuoteProbe())
    val state: StateFlow<QuoteProbe> = current
    private var asking: Job? = null

    suspend fun load() {
        val sources = plugins().installed.filter { it.prices != null }
        current.value = current.value.copy(sources = sources)
    }

    /** What was answered was about another code. */
    fun forget() {
        asking?.cancel()
        current.value = QuoteProbe(current.value.sources)
    }

    fun tryIt(q: AssetQuote, currency: Currency) {
        forget()
        val before = current.value
        current.value = before.copy(busy = true)
        asking = viewModelScope.launch {
            current.value = try {
                before.copy(found = ask(q.copy(code = q.code.trim()), currency))
            } catch (e: ApiError) {
                before.copy(error = e.message)
            }
        }
    }
}
