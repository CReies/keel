package io.creies.keel.plugins.data

import io.creies.keel.core.network.Http
import io.creies.keel.plugins.domain.OfferedPlugin
import io.creies.keel.plugins.domain.Plugin
import io.creies.keel.plugins.domain.PluginPreview
import io.creies.keel.plugins.domain.Plugins
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/** Everyone sees which ones there are. The rest is only for the administrator. */
class PluginsApi(private val http: Http) {
    suspend fun plugins() = http.get(Plugins.serializer(), "/plugins")

    /** Keel asks for the list outside: it may take a while. */
    suspend fun offers() = http.decode(ListSerializer(OfferedPlugin.serializer()), http.send("GET", "/plugins/official", isSlow = true).body)

    suspend fun install(id: String) = http.decode(Plugin.serializer(), http.send("POST", "/plugins/official/$id", isSlow = true).body)

    suspend fun preview(file: ByteArray) = http.decode(PluginPreview.serializer(), http.send("POST", "/plugins/file/preview", file.toRequestBody(FILE), isSlow = true).body)

    suspend fun install(file: ByteArray) = http.decode(Plugin.serializer(), http.send("POST", "/plugins/file", file.toRequestBody(FILE), isSlow = true).body)

    suspend fun remove(id: String) {
        http.send("DELETE", "/plugins/installed/$id")
    }

    private companion object {
        val FILE = "application/octet-stream".toMediaType()
    }
}
