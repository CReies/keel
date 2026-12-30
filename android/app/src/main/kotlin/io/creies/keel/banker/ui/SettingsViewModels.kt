package io.creies.keel.banker.ui

import io.creies.keel.banker.data.AssistantApi
import io.creies.keel.banker.data.BotApi
import io.creies.keel.banker.domain.AssistantStatus
import io.creies.keel.banker.domain.BotService
import io.creies.keel.banker.domain.BotStatus
import io.creies.keel.banker.domain.LocalServices
import io.creies.keel.banker.domain.SetupReading
import io.creies.keel.core.language.tr
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.screen.ScreenModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Keys stay in the editing field. Only the public settings live as long as the screen. */
class SetupViewModel(private val api: AssistantApi, private val notices: Notices) : ScreenModel() {
    private val status = MutableStateFlow<AssistantStatus?>(null)
    val state: StateFlow<AssistantStatus?> = status

    suspend fun load() {
        if (status.value == null) status.value = api.assistant()
    }

    private val services = MutableStateFlow<List<String>?>(null)

    /** Those that were added by hand. Empty until they are asked for. */
    val added: StateFlow<List<String>?> = services

    suspend fun loadServices() {
        services.value = api.localServices().urls
    }

    /** Answers the new one, as it was saved. */
    suspend fun saveServices(urls: List<String>): String? {
        val before = services.value.orEmpty()
        val now = api.saveLocalServices(LocalServices(urls)).urls
        services.value = now
        status.value = api.assistant()
        return now.firstOrNull { it !in before }
    }

    suspend fun save(read: SetupReading) {
        api.setUpAssistant(read.input())
        notices.say(tr("Banker configurado"))
    }
}

class BotViewModel(private val api: BotApi, private val service: BotService, private val notices: Notices) : ScreenModel() {
    private val status = MutableStateFlow<BotStatus?>(null)
    val state: StateFlow<BotStatus?> = status

    suspend fun refresh() {
        status.value = api.status()
    }

    suspend fun connect(token: String) {
        status.value = api.connect(token.trim())
    }

    suspend fun link() {
        status.value = api.newCode()
    }

    suspend fun unlink() {
        status.value = api.unlink()
        notices.say(tr("El bot ya no te responde"))
    }

    suspend fun disconnect() {
        status.value = api.disconnect()
        notices.say(tr("{label} desconectado", "label" to service.label))
    }
}
