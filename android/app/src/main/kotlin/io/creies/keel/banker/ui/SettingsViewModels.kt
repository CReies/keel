package io.creies.keel.banker.ui

import io.creies.keel.banker.data.AssistantApi
import io.creies.keel.banker.data.DiscordApi
import io.creies.keel.banker.domain.AssistantStatus
import io.creies.keel.banker.domain.DiscordStatus
import io.creies.keel.banker.domain.SetupReading
import io.creies.keel.session.Notices
import io.creies.keel.session.ScreenModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Keys stay in the editing field. Only the public settings live as long as the screen. */
class SetupViewModel(private val api: AssistantApi, private val notices: Notices) : ScreenModel() {
    private val status = MutableStateFlow<AssistantStatus?>(null)
    val state: StateFlow<AssistantStatus?> = status

    suspend fun load() {
        if (status.value == null) status.value = api.assistant()
    }

    suspend fun save(read: SetupReading) {
        api.setUpAssistant(read.input())
        notices.say("Banker configurado")
    }
}

class DiscordViewModel(private val api: DiscordApi, private val notices: Notices) : ScreenModel() {
    private val status = MutableStateFlow<DiscordStatus?>(null)
    val state: StateFlow<DiscordStatus?> = status

    suspend fun refresh() {
        status.value = api.discord()
    }

    suspend fun connect(token: String) {
        status.value = api.connectDiscord(token.trim())
    }

    suspend fun link() {
        status.value = api.discordCode()
    }

    suspend fun unlink() {
        status.value = api.unlinkDiscord()
        notices.say("El bot ya no te responde")
    }

    suspend fun disconnect() {
        status.value = api.disconnectDiscord()
        notices.say("Discord desconectado")
    }
}
