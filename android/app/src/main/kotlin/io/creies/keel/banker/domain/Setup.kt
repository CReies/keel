package io.creies.keel.banker.domain

import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.format.parseUsd
import io.creies.keel.core.format.usdInput
import io.creies.keel.core.language.tr
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The same rules as `web/src/banker/BankerSettings.tsx`. */

/** Where the voice is turned into text if the provider does not do it. */
private const val LISTENER_URL = "https://api.openai.com/v1"
private const val LISTENER_MODEL = "gpt-transcribe"
private const val LISTENER_PRICE = 4_500L
private const val LIMIT = 5_000_000L

/** `https://api.openai.com` of an address. Empty if it is not one. */
fun originOf(url: String): String = url.trim().toHttpUrlOrNull()?.let { u ->
    "${u.scheme}://${u.host}${if (u.port == HttpUrl.defaultPort(u.scheme)) "" else ":${u.port}"}"
}.orEmpty()

fun hostOf(url: String): String = originOf(url).substringAfter("://").ifEmpty { tr("tu proveedor") }

/** What is typed about the Banker. The keys are not here: they are never kept in the phone. */
@Serializable
data class SetupForm(
    val provider: Provider,
    val url: String,
    val model: String,
    val reads: Boolean = true,
    val input: String,
    val cached: String,
    val output: String,
    val listens: Boolean = true,
    val voiceUrl: String = LISTENER_URL,
    val voiceModel: String = LISTENER_MODEL,
    val voicePrice: String = usdInput(LISTENER_PRICE),
    val limit: String = usdInput(LIMIT),
    val keep: Int? = null,
    val accepted: Boolean = false,
    /** For the server it is like any other compatible one: it knows it by its address. */
    val isLocal: Boolean = false,
) {
    /** The prices that are known come with the model. */
    fun withModel(name: String, models: List<KnownModel>): SetupForm = models.find { it.model == name }?.let { priced(it.price) }.let { it ?: this }.copy(model = name)

    fun withProvider(p: Provider, models: List<KnownModel>): SetupForm {
        val m = models.find { it.provider == p } ?: return copy(provider = p, url = "", isLocal = false)
        return copy(provider = p, url = m.url, isLocal = false).withModel(m.model, models)
    }

    /** The one of this network. They rarely see, and almost none listens. */
    fun withLocal(services: List<String>) = copy(provider = Provider.Compatible, url = services.firstOrNull().orEmpty(), model = "", reads = false, listens = false, isLocal = true)

    private fun priced(p: ModelPrice) = copy(input = usdInput(p.input), cached = usdInput(p.cached), output = usdInput(p.output))
}

fun formOf(s: AssistantStatus): SetupForm {
    val was = s.settings
    val first = s.models.firstOrNull()
    val price = was?.price ?: first?.price ?: ModelPrice(0, 0, 0)
    val form = SetupForm(
        was?.provider ?: first?.provider ?: Provider.Compatible, was?.url ?: first?.url.orEmpty(), was?.model ?: first?.model.orEmpty(),
        input = usdInput(price.input), cached = usdInput(price.cached), output = usdInput(price.output),
    )
    if (was == null) return form
    val voice = was.voice
    return form.copy(
        reads = was.readsImages, listens = voice != null, voiceUrl = voice?.url ?: form.voiceUrl, voiceModel = voice?.model ?: form.voiceModel,
        voicePrice = voice?.let { usdInput(it.price) } ?: form.voicePrice, limit = usdInput(was.monthlyLimit), keep = was.keepDays, accepted = !s.staysHome,
        isLocal = was.provider == Provider.Compatible && s.isLocal(was.url),
    )
}

class SetupReading(val form: SetupForm, private val key: String, private val voiceKey: String, private val s: AssistantStatus) {
    private val was = s.settings

    /** A key is only good for the service it was given for. */
    private fun kept(state: KeyState?, before: String?, now: String) =
        if (before != null && originOf(before) == originOf(now)) state ?: KeyState.Missing else KeyState.Missing

    val keyState = kept(was?.key, was?.url, form.url)
    val voiceState = kept(was?.voice?.key, was?.voice?.url, form.voiceUrl)
    val sameService = originOf(form.voiceUrl) == originOf(form.url)
    val voiceIsLocal = s.isLocal(form.voiceUrl)
    val asksVoiceKey = form.listens && !sameService && !voiceIsLocal

    /** Nothing goes out and nothing is charged. */
    val staysHome = form.isLocal && (!form.listens || voiceIsLocal)

    /** Where what is written, or only what is said, goes. */
    val leavesTo = listOfNotNull(hostOf(form.url).takeIf { !form.isLocal }, hostOf(form.voiceUrl).takeIf { asksVoiceKey })
    private val prices = if (form.isLocal) listOf(0L, 0L, 0L) else listOf(form.input, form.cached, form.output).map(::parseUsd)
    private val voicePrice = if (voiceIsLocal) 0L else parseUsd(form.voicePrice)
    private val limit = parseUsd(form.limit) ?: 0L.takeIf { staysHome }
    val urlError = tr("Escribe la dirección del servicio.").takeIf { form.url.isBlank() }
    val modelError = tr("Escribe el nombre del modelo.").takeIf { form.model.isBlank() }
    val keyError = tr("Pega la clave.").takeIf { !form.isLocal && key.isBlank() && keyState != KeyState.Saved }
    val voiceKeyError = tr("Pega una clave de {hostOf}.", "hostOf" to hostOf(form.voiceUrl)).takeIf { asksVoiceKey && voiceKey.isBlank() && voiceState != KeyState.Saved }
    val limitError = tr("Escribe un monto en dólares, como 5.").takeIf { limit == null }
    val pricesError = tr("Escribe los precios en dólares, como {example}.", "example" to localDecimals("0.10")).takeIf { prices.any { it == null } || (form.listens && voicePrice == null) }
    val acceptedError = tr("Hace falta tu permiso para usarlo.").takeIf { !form.accepted && !staysHome }
    val isReady = listOfNotNull(urlError, modelError, keyError, voiceKeyError, limitError, pricesError, acceptedError).isEmpty()

    fun input() = AssistantInput(
        form.provider, form.url.trim(), form.model.trim(), key.trim().ifEmpty { null }, form.reads, ModelPrice(prices[0]!!, prices[1]!!, prices[2]!!),
        if (form.listens) VoiceInput(form.voiceUrl.trim(), form.voiceModel.trim(), voiceKey.trim().ifEmpty { null }, voicePrice!!) else null,
        limit!!, form.keep, form.accepted || staysHome,
    )
}
