package io.creies.keel.banker.data

import io.creies.keel.banker.domain.DiscordStatus
import io.creies.keel.core.network.Http
import io.creies.keel.core.network.JSON_TYPE
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.RequestBody.Companion.toRequestBody

class DiscordApi(private val http: Http) {
    suspend fun discord() = http.get(DiscordStatus.serializer(), "/discord")

    /** The server asks Discord whether it is good. */
    suspend fun connectDiscord(token: String) = http.decode(
        DiscordStatus.serializer(), http.send("PUT", "/discord", buildJsonObject { put("token", token) }.toString().toRequestBody(JSON_TYPE), isSlow = true).body,
    )

    suspend fun discordCode() = http.write(DiscordStatus.serializer(), "POST", "/discord/code")

    suspend fun unlinkDiscord() = http.write(DiscordStatus.serializer(), "DELETE", "/discord/link")

    suspend fun disconnectDiscord() = http.write(DiscordStatus.serializer(), "DELETE", "/discord")
}
