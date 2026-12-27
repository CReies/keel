package io.creies.keel.panel.data

import io.creies.keel.api.Client
import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.Store
import io.creies.keel.panel.domain.CurrencyTrend
import io.creies.keel.panel.domain.Period
import io.creies.keel.panel.domain.Summary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer

/** The figures of the panel. Those of the current month and the trends stay on the phone; the other periods, while the app is open. */
class Board(store: Store, private val client: Client) {
    private val current = Kept(store, "summary", Summary.serializer()) { ask(Period.monthOf()) }
    private val months = Kept(store, "trends", ListSerializer(CurrencyTrend.serializer())) { client.panel.trends() }
    private val seen = MutableStateFlow<Map<Period, Summary>>(emptyMap())

    val month: StateFlow<Summary?> = current.value
    val others: StateFlow<Map<Period, Summary>> = seen
    val trends: StateFlow<List<CurrencyTrend>?> = months.value

    private suspend fun ask(p: Period) = client.panel.summary(p.from, p.to)

    fun restore() {
        current.restore()
        months.restore()
    }

    suspend fun refresh(p: Period) {
        if (p == Period.monthOf()) current.refresh()
        else {
            val s = ask(p)
            seen.update { it + (p to s) }
        }
    }

    suspend fun refreshTrends() {
        months.refresh()
    }

    fun forget() {
        current.forget()
        months.forget()
        seen.value = emptyMap()
    }
}
