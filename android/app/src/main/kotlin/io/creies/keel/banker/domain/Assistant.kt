@file:OptIn(ExperimentalSerializationApi::class)

package io.creies.keel.banker.domain

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class Provider(val label: String) {
    @SerialName("openai") OpenAi("OpenAI"),
    @SerialName("anthropic") Anthropic("Anthropic"),
    @SerialName("compatible") Compatible("Otro compatible con OpenAI"),
}

@Serializable
enum class KeyState {
    @SerialName("missing") Missing,
    @SerialName("saved") Saved,
    @SerialName("unreadable") Unreadable,
}

/** In millionths of a dollar, for each million tokens. */
@Serializable
data class ModelPrice(val input: Long, val cached: Long, val output: Long)

@Serializable
data class KnownModel(val provider: Provider, val url: String, val model: String, val price: ModelPrice)

/** The key is that of the model if it is [KeyState.Missing]. The price, for each minute. */
@Serializable
data class VoiceSettings(val url: String, val model: String, val key: KeyState, val price: Long)

@Serializable
data class AssistantSettings(
    val provider: Provider,
    val url: String,
    val model: String,
    /** Never the key itself. */
    val key: KeyState,
    @SerialName("reads_images") val readsImages: Boolean,
    val price: ModelPrice,
    val voice: VoiceSettings? = null,
    @SerialName("monthly_limit") val monthlyLimit: Long,
    @SerialName("keep_days") val keepDays: Int? = null,
)

@Serializable
data class AssistantStatus(
    /** Empty until it is set up. */
    val settings: AssistantSettings? = null,
    val ready: Boolean,
    val listens: Boolean,
    /** Of this month, in millionths of a dollar. */
    val spent: Long,
    val stopped: Boolean,
    val models: List<KnownModel> = emptyList(),
    /** The services that can be asked. */
    val allowed: List<String> = emptyList(),
    /** Those that are in the network of Keel: they need no key and nothing goes out. */
    val local: List<String> = emptyList(),
) {
    fun isLocal(url: String) = local.any { originOf(it) == originOf(url) }

    /** What is written and said to it does not leave the network. */
    val staysHome get() = settings != null && isLocal(settings.url) && (settings.voice == null || isLocal(settings.voice.url))
}

/** The models of the network that the administrator lets everyone use. */
@Serializable
data class LocalServices(val urls: List<String>)

/** Without a key, the one already saved stays. */
@Serializable
data class VoiceInput(val url: String, val model: String, @EncodeDefault(EncodeDefault.Mode.NEVER) val key: String? = null, val price: Long)

@Serializable
data class AssistantInput(
    val provider: Provider,
    val url: String,
    val model: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val key: String? = null,
    @SerialName("reads_images") val readsImages: Boolean,
    val price: ModelPrice,
    val voice: VoiceInput?,
    @SerialName("monthly_limit") val monthlyLimit: Long,
    @SerialName("keep_days") val keepDays: Int?,
    /** What is written, photographed or said goes out to the provider. */
    val accepted: Boolean,
)

@Serializable
data class DiscordStatus(
    val token: KeyState,
    val connected: Boolean,
    /** Discord did not accept the token: it has to be written again. */
    val rejected: Boolean,
    @SerialName("bot_name") val botName: String? = null,
    /** Where the bot is added to a server. */
    val invite: String? = null,
    /** The account of Discord it answers about these finances. */
    val linked: String? = null,
    /** What that person has to write to it, while it lasts. */
    val code: String? = null,
)
