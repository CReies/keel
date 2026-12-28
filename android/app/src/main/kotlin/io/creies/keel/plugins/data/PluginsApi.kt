package io.creies.keel.plugins.data

import io.creies.keel.banker.domain.KeyState
import io.creies.keel.core.network.Http
import io.creies.keel.plugins.domain.OfferedPlugin
import io.creies.keel.plugins.domain.Plugin
import io.creies.keel.plugins.domain.PluginPreview
import io.creies.keel.plugins.domain.Plugins
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/** Everyone sees which ones there are. The rest is only for the administrator. */
class PluginsApi(private val http: Http) {
    suspend fun plugins() = http.get(Plugins.serializer(), "/plugins")

    /** Keel asks for the list outside: it may take a while. */
    suspend fun offers() = http.decode(ListSerializer(OfferedPlugin.serializer()), http.send("GET", "/plugins/official", isSlow = true).body)

    suspend fun install(id: String, sites: List<String>) = http.decode(Plugin.serializer(), http.send("POST", "/plugins/official/$id${accepting(sites)}", isSlow = true).body)

    suspend fun preview(file: ByteArray) = http.decode(PluginPreview.serializer(), http.send("POST", "/plugins/file/preview", file.toRequestBody(FILE), isSlow = true).body)

    suspend fun install(file: ByteArray, sites: List<String>) = http.decode(Plugin.serializer(), http.send("POST", "/plugins/file${accepting(sites)}", file.toRequestBody(FILE), isSlow = true).body)

    suspend fun remove(id: String) {
        http.send("DELETE", "/plugins/installed/$id")
    }

    /** An empty one deletes it. */
    suspend fun saveKey(id: String, key: String) = http.write(KeyState.serializer(), "PUT", "/plugins/installed/$id/key", buildJsonObject { put("key", key) })

    /** The ones that were shown and accepted. Keel refuses it if it asks for another. */
    private fun accepting(sites: List<String>) = if (sites.isEmpty()) "" else "?sites=${sites.joinToString(",")}"

    private companion object {
        val FILE = "application/octet-stream".toMediaType()
    }
}
