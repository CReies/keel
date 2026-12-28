package io.creies.keel.plugins.ui

import androidx.compose.runtime.Composable
import io.creies.keel.core.files.readUpTo
import io.creies.keel.core.format.listed
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.plugins.data.PluginsApi
import io.creies.keel.plugins.domain.OfferedPlugin
import io.creies.keel.plugins.domain.Plugin
import io.creies.keel.plugins.domain.PluginPreview
import io.creies.keel.plugins.domain.Plugins
import io.creies.keel.session.Notices
import io.creies.keel.session.ScreenModel
import io.creies.keel.session.screenModel
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** What Keel accepts. */
private const val MAX_FILE = 9_000_000

/** The one that is being looked at, before doing anything with it. */
sealed interface Shown {
    data class Installed(val plugin: Plugin) : Shown
    data class Offer(val offer: OfferedPlugin) : Shown
    class File(val data: ByteArray, val preview: PluginPreview) : Shown
}

class PluginsViewModel(private val api: PluginsApi, private val notices: Notices) : ScreenModel() {
    private val known = MutableStateFlow<Plugins?>(null)
    val plugins: StateFlow<Plugins?> = known
    private val list = MutableStateFlow<List<OfferedPlugin>?>(null)
    val offers: StateFlow<List<OfferedPlugin>?> = list
    private val current = MutableStateFlow<Shown?>(null)
    val shown: StateFlow<Shown?> = current

    suspend fun load() {
        known.value = api.plugins()
    }

    suspend fun loadOffers() {
        list.value = api.offers()
    }

    fun show(what: Shown?) {
        current.value = what
    }

    suspend fun choose(open: () -> InputStream?) {
        val data = withContext(Dispatchers.IO) { runCatching { open()?.use { it.readUpTo(MAX_FILE) } }.getOrNull() } ?: throw ApiError(ErrorDetail("plugin_damaged"))
        current.value = Shown.File(data, api.preview(data))
    }

    suspend fun install(offer: OfferedPlugin) = installed(listOf(api.install(offer.id)))

    suspend fun install(file: Shown.File) = installed(listOf(api.install(file.data)))

    suspend fun installAll(offers: List<OfferedPlugin>) = installed(offers.map { api.install(it.id) })

    private fun installed(done: List<Plugin>) = notices.say("${done.map { it.name }.listed()} ${if (done.size == 1) "instalado" else "instalados"}")

    suspend fun update(plugin: Plugin) {
        val now = api.install(plugin.id)
        notices.say("${now.name} quedó en la versión ${now.version}")
    }

    suspend fun remove(plugin: Plugin) {
        api.remove(plugin.id)
        notices.say("${plugin.name} se quitó")
    }
}

@Composable
internal fun pluginsModel() = screenModel { PluginsViewModel(client.plugins, notices) }
