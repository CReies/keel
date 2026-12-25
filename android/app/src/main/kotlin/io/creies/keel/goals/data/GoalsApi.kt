package io.creies.keel.goals.data

import io.creies.keel.api.Goal
import io.creies.keel.api.GoalData
import io.creies.keel.api.GoalList
import io.creies.keel.api.GoalShare
import io.creies.keel.api.Purchase
import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.Http
import io.creies.keel.core.network.fieldsOf
import io.creies.keel.core.network.json
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class GoalsApi(private val http: Http) {
    suspend fun goals() = http.get(GoalList.serializer(), "/goals")

    /** Repeating it with the same identifier does not add another. */
    suspend fun addGoal(id: String, currency: Currency, d: GoalData) =
        http.write(Goal.serializer(), "POST", "/goals", fieldsOf(GoalData.serializer(), d, "id" to JsonPrimitive(id), "currency" to JsonPrimitive(currency.name)))

    suspend fun changeGoal(g: Goal, d: GoalData) =
        http.write(Goal.serializer(), "PUT", "/goals/${g.id}", fieldsOf(GoalData.serializer(), d, "version" to JsonPrimitive(g.version)))

    suspend fun deleteGoal(g: Goal) {
        http.send("DELETE", "/goals/${g.id}?version=${g.version}")
    }

    suspend fun shareGoal(g: Goal, shares: List<GoalShare>) = http.write(
        Goal.serializer(), "PUT", "/goals/${g.id}/shares",
        buildJsonObject {
            put("version", g.version)
            put("shares", json.encodeToJsonElement(ListSerializer(GoalShare.serializer()), shares))
        },
    )

    /** A purchase has its own date. */
    suspend fun closeGoal(id: String, date: String, purchase: Purchase?) = http.write(
        Goal.serializer(), "PUT", "/goals/$id/closing",
        buildJsonObject {
            put("date", date)
            put("purchase", purchase?.let { json.encodeToJsonElement(Purchase.serializer(), it) } ?: JsonNull)
        },
    )

    suspend fun reopenGoal(id: String) = http.write(Goal.serializer(), "DELETE", "/goals/$id/closing")
}
