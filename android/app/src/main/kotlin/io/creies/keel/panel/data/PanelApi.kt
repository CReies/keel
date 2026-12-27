package io.creies.keel.panel.data

import io.creies.keel.core.network.Http
import io.creies.keel.panel.domain.CurrencyTrend
import io.creies.keel.panel.domain.Summary
import kotlinx.serialization.builtins.ListSerializer

class PanelApi(private val http: Http) {
    suspend fun summary(from: String, to: String) = http.get(Summary.serializer(), "/summary?from=$from&to=$to&compare=previous")

    suspend fun trends() = http.get(ListSerializer(CurrencyTrend.serializer()), "/trends")
}
