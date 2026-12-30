package io.creies.keel.investments.ui.asset

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import io.creies.keel.core.network.ApiError
import io.creies.keel.investments.domain.Fund
import io.creies.keel.session.screen.ScreenModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** While typing. */
private const val PAUSE = 300L

@Immutable
data class FundSearch(val text: String = "", /** `null` while it is asked. */ val found: List<Fund>? = null, val error: String? = null) {
    val wanted get() = text.trim()

    /** With less, there would be too many. */
    val isLongEnough get() = wanted.length > 2
}

/** Looks for a fund in the public data. */
class FundSearchViewModel(draft: String?, private val ask: suspend (text: String) -> List<Fund>) : ScreenModel() {
    private val current = MutableStateFlow(FundSearch(draft.orEmpty()))
    val state: StateFlow<FundSearch> = current
    private var searching: Job? = null

    init {
        search()
    }

    override fun draft() = current.value.text

    fun type(text: String) {
        val before = current.value
        if (text.trim() == before.wanted) {
            current.value = before.copy(text = text)
            return
        }
        current.value = FundSearch(text)
        search()
    }

    private fun search() {
        searching?.cancel()
        val wanted = current.value
        if (!wanted.isLongEnough) return
        searching = viewModelScope.launch {
            delay(PAUSE)
            try {
                val found = ask(wanted.wanted)
                current.value = current.value.copy(found = found)
            } catch (e: ApiError) {
                current.value = current.value.copy(error = e.message)
            }
        }
    }
}
