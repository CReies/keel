package io.creies.keel.investments.data

import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.Http
import io.creies.keel.investments.domain.ExchangeRate
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class RatesApi(private val http: Http) {
    suspend fun rates(date: String) = http.get(ListSerializer(ExchangeRate.serializer()), "/rates?date=$date")

    suspend fun setRate(currency: Currency, date: String, rate: String) = http.write(
        ListSerializer(ExchangeRate.serializer()), "PUT", "/rates",
        buildJsonObject {
            put("currency", currency.name)
            put("date", date)
            put("rate", rate)
        },
    )
}
