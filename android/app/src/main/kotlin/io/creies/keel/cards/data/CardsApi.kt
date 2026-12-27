package io.creies.keel.cards.data

import io.creies.keel.cards.domain.CardSettings
import io.creies.keel.cards.domain.CardSummary
import io.creies.keel.cards.domain.CardView
import io.creies.keel.cards.domain.Simulation
import io.creies.keel.cards.domain.StatementInput
import io.creies.keel.core.network.Http
import io.creies.keel.core.network.json
import kotlinx.serialization.builtins.ListSerializer

class CardsApi(private val http: Http) {
    suspend fun cards() = http.get(ListSerializer(CardSummary.serializer()), "/cards")

    suspend fun card(id: String) = http.get(CardView.serializer(), "/cards/$id")

    suspend fun configure(id: String, d: CardSettings) =
        http.write(CardView.serializer(), "PUT", "/cards/$id", json.encodeToJsonElement(CardSettings.serializer(), d))

    /** Records the interest and the fees that a cutoff charged. */
    suspend fun recordCosts(id: String, cutoff: String) = http.write(CardView.serializer(), "POST", "/cards/$id/statements/$cutoff/costs")

    suspend fun typeStatement(id: String, cutoff: String, d: StatementInput) =
        http.write(CardView.serializer(), "PUT", "/cards/$id/statements/$cutoff", StatementInput.serializer(), d)

    suspend fun forgetStatement(id: String, cutoff: String) = http.write(CardView.serializer(), "DELETE", "/cards/$id/statements/$cutoff")

    suspend fun simulate(id: String, amount: Long, date: String, target: String?) =
        http.get(Simulation.serializer(), "/cards/$id/simulation?amount=$amount&date=$date${target?.let { "&target=$it" }.orEmpty()}")
}
