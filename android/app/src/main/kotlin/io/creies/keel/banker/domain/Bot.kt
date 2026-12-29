package io.creies.keel.banker.domain

import io.creies.keel.core.language.tr
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The services where the Banker also answers. */
enum class BotService(val path: String, val label: String, val tokenHelp: String) {
    Discord("discord", "Discord", tr("Lo da Discord al crear el bot, en su página para desarrolladores. Se guarda cifrado y no se vuelve a mostrar.")),
    Telegram("telegram", "Telegram", tr("Lo da @BotFather en Telegram al crear el bot con /newbot. Usa uno solo para Keel. Se guarda cifrado y no se vuelve a mostrar.")),
}

@Serializable
data class BotStatus(
    val token: KeyState,
    val connected: Boolean,
    /** The service did not accept the token: it has to be written again. */
    val rejected: Boolean,
    @SerialName("bot_name") val botName: String? = null,
    /** Where the bot is found: to add it to a server, or to talk to it with the code already written. */
    val invite: String? = null,
    /** The account it answers about these finances. */
    val linked: String? = null,
    /** What that person has to write to it, while it lasts. */
    val code: String? = null,
)
