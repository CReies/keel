package io.creies.keel.investments.data

import io.creies.keel.core.network.Http
import io.creies.keel.core.network.json
import io.creies.keel.investments.domain.Asset
import io.creies.keel.investments.domain.AssetDetail
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.Cdt
import io.creies.keel.investments.domain.CdtReceipt
import io.creies.keel.investments.domain.CdtTerms
import io.creies.keel.investments.domain.Fund
import io.creies.keel.investments.domain.Funding
import io.creies.keel.investments.domain.Holder
import io.creies.keel.investments.domain.Operation
import io.creies.keel.investments.domain.Portfolio
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl

class InvestmentsApi(private val http: Http) {
    suspend fun investments() = http.get(Portfolio.serializer(), "/investments")

    /** Asks the public sources again. Whether all of them answered. */
    suspend fun refreshPrices() = http.decode(Boolean.serializer(), http.send("POST", "/prices/refresh", isSlow = true).body)

    private fun named(name: String, terms: CdtTerms, vararg more: Pair<String, JsonElement>) = JsonObject(
        mapOf("name" to JsonPrimitive(name), "terms" to json.encodeToJsonElement(CdtTerms.serializer(), terms)) + more,
    )

    suspend fun addCdt(id: String, holder: Holder, name: String, terms: CdtTerms, funding: Funding?) = http.write(
        Cdt.serializer(), "POST", "/cdts",
        named(
            name, terms, "id" to JsonPrimitive(id), "place" to json.encodeToJsonElement(Holder.serializer(), holder),
            "funding" to (funding?.let { json.encodeToJsonElement(Funding.serializer(), it) } ?: JsonNull),
        ),
    )

    suspend fun changeCdt(c: Cdt, name: String, terms: CdtTerms) = http.write(Cdt.serializer(), "PUT", "/cdts/${c.id}", named(name, terms, "version" to JsonPrimitive(c.version)))

    /** The new one, with what the previous one gave. */
    suspend fun renewCdt(c: Cdt, id: String, date: String, amount: Long, name: String, terms: CdtTerms) =
        http.write(Cdt.serializer(), "POST", "/cdts/${c.id}/renewal", named(name, terms, "id" to JsonPrimitive(id), "date" to JsonPrimitive(date), "amount" to JsonPrimitive(amount)))

    suspend fun deleteCdt(c: Cdt) {
        http.send("DELETE", "/cdts/${c.id}?version=${c.version}")
    }

    /** The interest of a date or, without one, the end. */
    suspend fun receive(cdt: String, payment: String?, d: CdtReceipt) = http.write(Cdt.serializer(), "PUT", receiptPath(cdt, payment), CdtReceipt.serializer(), d)

    suspend fun forgetReceipt(cdt: String, payment: String?) = http.write(Cdt.serializer(), "DELETE", receiptPath(cdt, payment))

    private fun receiptPath(cdt: String, payment: String?) = "/cdts/$cdt/${if (payment == null) "closing" else "payments/$payment"}"

    suspend fun asset(id: String) = http.get(AssetDetail.serializer(), "/assets/$id")

    private fun about(name: String, kind: AssetKind, fund: String?, vararg more: Pair<String, JsonElement>) = JsonObject(
        mapOf("name" to JsonPrimitive(name), "kind" to json.encodeToJsonElement(AssetKind.serializer(), kind), "fund_code" to JsonPrimitive(fund)) + more,
    )

    suspend fun addAsset(id: String, holder: Holder, name: String, kind: AssetKind, fund: String?) =
        http.write(AssetDetail.serializer(), "POST", "/assets", about(name, kind, fund, "id" to JsonPrimitive(id), "place" to json.encodeToJsonElement(Holder.serializer(), holder)))

    suspend fun changeAsset(a: Asset, name: String, kind: AssetKind, fund: String?) =
        http.write(AssetDetail.serializer(), "PUT", "/assets/${a.id}", about(name, kind, fund, "version" to JsonPrimitive(a.version)))

    suspend fun deleteAsset(a: Asset) {
        http.send("DELETE", "/assets/${a.id}?version=${a.version}")
    }

    suspend fun operate(asset: String, o: Operation) = http.write(AssetDetail.serializer(), "PUT", "/assets/$asset/operations", Operation.serializer(), o)

    suspend fun deleteOperation(asset: String, id: String, version: Long) = http.write(AssetDetail.serializer(), "DELETE", "/assets/$asset/operations/$id?version=$version")

    suspend fun setPrice(asset: String, date: String, price: String) = http.write(
        AssetDetail.serializer(), "PUT", "/assets/$asset/prices",
        buildJsonObject {
            put("date", date)
            put("price", price)
        },
    )

    suspend fun deletePrice(asset: String, date: String) = http.write(AssetDetail.serializer(), "DELETE", "/assets/$asset/prices/$date")

    suspend fun funds(text: String) = http.get(ListSerializer(Fund.serializer()), "/funds?${"http://keel/".toHttpUrl().newBuilder().addQueryParameter("text", text).build().encodedQuery}")
}
