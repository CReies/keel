package io.creies.keel.banker.data

import io.creies.keel.banker.domain.BotService
import io.creies.keel.banker.domain.BotStatus
import io.creies.keel.core.network.Http
import io.creies.keel.core.network.JSON_TYPE
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.RequestBody.Companion.toRequestBody

/** The bot of a service. The server has the same for each one. */
class BotApi(private val http: Http, service: BotService) {
    private val path = "/${service.path}"

    suspend fun status() = http.get(BotStatus.serializer(), path)

    /** The server asks the service whether it is good. */
    suspend fun connect(token: String) = http.decode(
        BotStatus.serializer(), http.send("PUT", path, buildJsonObject { put("token", token) }.toString().toRequestBody(JSON_TYPE), isSlow = true).body,
    )

    suspend fun newCode() = http.write(BotStatus.serializer(), "POST", "$path/code")

    suspend fun unlink() = http.write(BotStatus.serializer(), "DELETE", "$path/link")

    suspend fun disconnect() = http.write(BotStatus.serializer(), "DELETE", path)
}
