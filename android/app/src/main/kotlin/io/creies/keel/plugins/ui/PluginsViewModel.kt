package io.creies.keel.plugins.ui

import androidx.compose.runtime.Composable
import io.creies.keel.core.files.readUpTo
import io.creies.keel.core.format.listed
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.plugins.data.PluginsApi
import io.creies.keel.plugins.domain.OfferedPlugin
import io.creies.keel.plugins.domain.Plugin
import io.creies.keel.plugins.domain.PluginPreview
import io.creies.keel.plugins.domain.Plugins
import io.creies.keel.plugins.domain.missesKey
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.screen.screenModel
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

    /** Each one with the sites that its dialog showed. */
    suspend fun install(offer: OfferedPlugin) = installed(listOf(api.install(offer.id, offer.newSites)))

    suspend fun install(file: Shown.File) = installed(listOf(api.install(file.data, file.preview.newSites)))

    suspend fun installAll(offers: List<OfferedPlugin>) = installed(offers.map { api.install(it.id, it.newSites) })

    private fun installed(done: List<Plugin>) {
        val names = done.map { it.name }.listed()
        val said = if (done.size == 1) tr("{name} instalado", "name" to names) else tr("{names} instalados", "names" to names)
        notices.say(if (done.any { it.missesKey }) tr("{said}. Ábrelo para escribir su clave", "said" to said) else said)
    }

    /** With one touch, unless it wants to ask another site: that is seen first. */
    suspend fun update(offer: OfferedPlugin) {
        if (offer.newSites.isNotEmpty()) return show(Shown.Offer(offer))
        val now = api.install(offer.id, emptyList())
        notices.say(tr("{name} quedó en la versión {version}", "name" to now.name, "version" to now.version))
    }

    /** An empty one deletes it. */
    suspend fun saveKey(plugin: Plugin, key: String) {
        val state = api.saveKey(plugin.id, key)
        notices.say(if (key.isEmpty()) tr("Clave borrada") else tr("Clave guardada"))
        val prices = plugin.prices ?: return
        if ((current.value as? Shown.Installed)?.plugin?.id == plugin.id) show(Shown.Installed(plugin.copy(prices = prices.copy(key = prices.key?.copy(state = state)))))
    }

    suspend fun remove(plugin: Plugin) {
        api.remove(plugin.id)
        notices.say(tr("{name} se quitó", "name" to plugin.name))
    }
}

@Composable
internal fun pluginsModel() = screenModel { PluginsViewModel(client.plugins, notices) }
