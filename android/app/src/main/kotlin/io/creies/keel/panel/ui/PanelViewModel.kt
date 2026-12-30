package io.creies.keel.panel.ui

import io.creies.keel.core.network.ApiError
import io.creies.keel.panel.data.Board
import io.creies.keel.panel.domain.Period
import io.creies.keel.panel.domain.Summary
import io.creies.keel.session.screen.ScreenModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

/** The figures of a period. While another one arrives, the last one that was seen. */
data class Shown(val period: Period, val summary: Summary, val isOld: Boolean)

data class PanelState(val shown: Shown? = null, val error: ApiError? = null) {
    fun display(period: Period, month: Summary?, others: Map<Period, Summary>): PanelState {
        // What was kept may be of a month that is already over.
        val now = month?.takeIf { it.period.from == period.from && !period.isYear } ?: others[period]
        val next = if (now != null) Shown(period, now, false) else shown?.copy(isOld = shown.period != period)
        return copy(shown = next)
    }
}

class PanelViewModel(period: Period, private val board: Board, private val onFailure: (ApiError) -> Unit) : ScreenModel() {
    private val current = MutableStateFlow(PanelState().display(period, board.month.value, board.others.value))
    val state: StateFlow<PanelState> = current
    val trends = board.trends

    suspend fun follow(period: Period) {
        current.value = current.value.copy(error = null)
        combine(board.month, board.others) { month, others -> month to others }.collect { (month, others) ->
            current.value = current.value.display(period, month, others)
        }
    }

    suspend fun refresh(period: Period) {
        try {
            board.refresh(period)
            current.value = current.value.copy(error = null)
        } catch (e: ApiError) {
            onFailure(e)
            current.value = current.value.copy(error = e)
        }
    }

    suspend fun refreshTrends() {
        try {
            board.refreshTrends()
        } catch (e: ApiError) {
            // The figures above already say it.
            onFailure(e)
        }
    }
}
