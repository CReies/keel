@file:OptIn(ExperimentalSerializationApi::class)

package io.creies.keel.api

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What is set up in Keel. As in `web/src/api/types`. */

/** A phone or a browser that is logged in. */
@Serializable
data class Device(
    val id: String,
    /** Empty in the browsers. */
    val name: String,
    /** To the day. */
    @SerialName("seen_at") val seenAt: Long,
    /** Whether it is a phone with the app. */
    val app: Boolean,
    /** The one that is asking. */
    val current: Boolean,
)

@Serializable
data class User(
    val id: String,
    val name: String,
    val admin: Boolean,
    val active: Boolean,
    /** Has a code that was not used yet. */
    val invited: Boolean,
)

/** The only time the code is told. */
@Serializable
data class Invitation(val user: User, val code: String, /** Seconds since 1970. */ @SerialName("expires_at") val expiresAt: Long)

@Serializable
data class BackupFile(val name: String, val bytes: Long, /** Seconds since 1970. */ @SerialName("created_at") val createdAt: Long)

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
)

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
