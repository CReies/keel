package io.creies.keel.transactions.data

import io.creies.keel.core.network.Http
import io.creies.keel.core.network.json
import io.creies.keel.transactions.domain.BatchResult
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Suggestions
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionPage
import java.io.File
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody

class TransactionsClient(private val http: Http) : TransactionsApi, FilesApi {
    override suspend fun attach(transaction: String, id: String, name: String, content: File): Transaction {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("id", id)
            .addFormDataPart("file", name, content.asRequestBody("application/octet-stream".toMediaType()))
        return http.decode(Transaction.serializer(), http.send("POST", "/transactions/$transaction/files", form.build(), isSlow = true).body)
    }

    override suspend fun detach(transaction: String, id: String) = http.write(Transaction.serializer(), "DELETE", "/transactions/$transaction/files/$id")

    override suspend fun create(d: TransactionInput) =
        http.write(Transaction.serializer(), "POST", "/transactions", json.encodeToJsonElement(TransactionInput.serializer(), d))

    override suspend fun find(id: String) = http.get(Transaction.serializer(), "/transactions/$id")

    override suspend fun replace(d: TransactionInput, version: Long): Transaction {
        val data = json.encodeToJsonElement(TransactionInput.serializer(), d) as JsonObject
        return http.write(Transaction.serializer(), "PUT", "/transactions/${d.id}", JsonObject(data + ("version" to JsonPrimitive(version))))
    }

    override suspend fun delete(id: String, version: Long) {
        val body = buildJsonObject {
            putJsonArray("transactions") {
                addJsonObject {
                    put("id", id)
                    put("version", version)
                }
            }
            putJsonObject("change") { put("action", "delete") }
        }
        http.write(BatchResult.serializer(), "POST", "/transactions/batch", body)
    }

    suspend fun restore(id: String) {
        val body = buildJsonObject { putJsonArray("ids") { add(JsonPrimitive(id)) } }
        http.write(BatchResult.serializer(), "POST", "/transactions/restore", body)
    }

    suspend fun transactions(filter: Filter, before: String? = null, limit: Int = 50): TransactionPage {
        val url = urlOf(filter)
        before?.let { url.addQueryParameter("before", it) }
        url.addQueryParameter("limit", limit.toString())
        return http.get(TransactionPage.serializer(), "/transactions?${url.build().encodedQuery}")
    }

    /** Whether they were seen in the bank, in one of their accounts. */
    suspend fun verify(account: String, list: List<Transaction>, verified: Boolean) {
        val body = buildJsonObject {
            putJsonArray("transactions") {
                list.forEach { m ->
                    addJsonObject {
                        put("id", m.id)
                        put("version", m.version)
                    }
                }
            }
            putJsonObject("change") {
                put("action", "verify")
                put("account_id", account)
                put("verified", verified)
            }
        }
        http.write(BatchResult.serializer(), "POST", "/transactions/batch", body)
    }

    suspend fun suggestions() = http.get(Suggestions.serializer(), "/suggestions")
}

private fun urlOf(filter: Filter) = "http://keel/".toHttpUrl().newBuilder().apply { filter.query().forEach { (k, v) -> addQueryParameter(k, v) } }

/** The CSV with what matches a filter. */
fun exportPath(filter: Filter): String = "/transactions/export" + urlOf(filter).build().encodedQuery?.let { "?$it" }.orEmpty()
