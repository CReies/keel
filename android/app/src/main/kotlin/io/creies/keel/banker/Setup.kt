package io.creies.keel.banker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.creies.keel.api.AssistantInput
import io.creies.keel.api.AssistantSettings
import io.creies.keel.api.AssistantStatus
import io.creies.keel.api.KeyState
import io.creies.keel.api.KnownModel
import io.creies.keel.api.ModelPrice
import io.creies.keel.api.Provider
import io.creies.keel.api.VoiceInput
import io.creies.keel.core.design.charts.Gauge
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.Chip
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.parseUsd
import io.creies.keel.core.format.usdInput
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.rememberSaving
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** The same rules as `web/src/banker/BankerSettings.tsx`. */

/** Where the voice is turned into text if the provider does not do it. */
private const val LISTENER_URL = "https://api.openai.com/v1"
private const val LISTENER_MODEL = "gpt-transcribe"
private const val LISTENER_PRICE = 4_500L
private const val LIMIT = 5_000_000L

private val KEEP = listOf(null to "Siempre", 365 to "Un año", 90 to "90 días", 30 to "30 días")

/** `https://api.openai.com` of an address. Empty if it is not one. */
fun originOf(url: String): String = url.trim().toHttpUrlOrNull()?.let { u ->
    "${u.scheme}://${u.host}${if (u.port == HttpUrl.defaultPort(u.scheme)) "" else ":${u.port}"}"
}.orEmpty()

fun hostOf(url: String): String = originOf(url).substringAfter("://").ifEmpty { "tu proveedor" }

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
) {
    /** The prices that are known come with the model. */
    fun withModel(name: String, models: List<KnownModel>): SetupForm = models.find { it.model == name }?.let { priced(it.price) }.let { it ?: this }.copy(model = name)

    fun withProvider(p: Provider, models: List<KnownModel>): SetupForm {
        val m = models.find { it.provider == p } ?: return copy(provider = p, url = "")
        return copy(provider = p, url = m.url).withModel(m.model, models)
    }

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
        voicePrice = voice?.let { usdInput(it.price) } ?: form.voicePrice, limit = usdInput(was.monthlyLimit), keep = was.keepDays, accepted = true,
    )
}

class SetupReading(val form: SetupForm, private val key: String, private val voiceKey: String, private val was: AssistantSettings?) {
    /** A key is only good for the service it was given for. */
    private fun kept(state: KeyState?, before: String?, now: String) =
        if (before != null && originOf(before) == originOf(now)) state ?: KeyState.Missing else KeyState.Missing

    val keyState = kept(was?.key, was?.url, form.url)
    val voiceState = kept(was?.voice?.key, was?.voice?.url, form.voiceUrl)
    val sameService = originOf(form.voiceUrl) == originOf(form.url)
    private val prices = listOf(form.input, form.cached, form.output).map(::parseUsd)
    private val voicePrice = parseUsd(form.voicePrice)
    private val limit = parseUsd(form.limit)
    val urlError = "Escribe la dirección del servicio.".takeIf { form.url.isBlank() }
    val modelError = "Escribe el nombre del modelo.".takeIf { form.model.isBlank() }
    val keyError = "Pega la clave.".takeIf { key.isBlank() && keyState != KeyState.Saved }
    val voiceKeyError = "Pega una clave de ${hostOf(form.voiceUrl)}.".takeIf { form.listens && !sameService && voiceKey.isBlank() && voiceState != KeyState.Saved }
    val limitError = "Escribe un monto en dólares, como 5.".takeIf { limit == null }
    val pricesError = "Escribe los precios en dólares, como 0,10.".takeIf { prices.any { it == null } || (form.listens && voicePrice == null) }
    val acceptedError = "Hace falta tu permiso para usarlo.".takeIf { !form.accepted }
    val isReady = listOfNotNull(urlError, modelError, keyError, voiceKeyError, limitError, pricesError, acceptedError).isEmpty()

    fun input() = AssistantInput(
        form.provider, form.url.trim(), form.model.trim(), key.trim().ifEmpty { null }, form.reads, ModelPrice(prices[0]!!, prices[1]!!, prices[2]!!),
        if (form.listens) VoiceInput(form.voiceUrl.trim(), form.voiceModel.trim(), voiceKey.trim().ifEmpty { null }, voicePrice!!) else null,
        limit!!, form.keep, form.accepted,
    )
}

@Composable
fun SetUpBankerScreen(place: Place.SetUpBanker) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    var status by remember { mutableStateOf<AssistantStatus?>(null) }
    val asked = rememberAsked { if (status == null) status = session.client.assistant.assistant() }
    val s = status
    if (s == null) return Column {
        Header("Banker", onBack = navigator::back, close = true)
        Unseen(asked)
    }
    SetupFields(place, s)
}

private val URI = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri)
private val PLAIN = KeyboardOptions(autoCorrectEnabled = false)
private val DECIMAL = KeyboardOptions(keyboardType = KeyboardType.Decimal)

/** Never shown nor kept: closing the screen forgets it. */
@Composable
private fun SecretEntry(label: String, value: String, onChange: (String) -> Unit, tag: String, help: String?, error: String?) = TextEntry(
    label, value, onChange, tag, help = help, error = error, limit = 500, keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password), look = PasswordVisualTransformation(),
)

private fun savedText(state: KeyState) = when (state) {
    KeyState.Saved -> "Ya hay una guardada. Escribe otra solo para cambiarla."
    KeyState.Unreadable -> "La clave se guardó en otra instalación: escríbela de nuevo."
    KeyState.Missing -> null
}

@Composable
private fun SetupFields(place: Place.SetUpBanker, s: AssistantStatus) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val was = s.settings
    var form by rememberSaveable(stateSaver = jsonSaver(SetupForm.serializer())) { mutableStateOf(formOf(s)) }
    var key by remember { mutableStateOf("") }
    var voiceKey by remember { mutableStateOf("") }
    var showsPrices by rememberSaveable { mutableStateOf(false) }
    val read = remember(form, key, voiceKey, s) { SetupReading(form, key, voiceKey, was) }
    FormPage(
        "Banker", "Guardar", navigator::back,
        {
            saving.save(read.isReady, { navigator.leave(place) }) {
                session.client.assistant.setUpAssistant(read.input())
                session.notices.say("Banker configurado")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !read.isReady, isOffline = !connection.online,
    ) {
        if (was != null) {
            Gauge(if (was.monthlyLimit > 0) (s.spent.toDouble() / was.monthlyLimit).toFloat() else 0f, if (s.stopped) palette.alert else palette.accent, height = 10.dp)
            Muted("Este mes: ${usd(s.spent)} de ${usd(was.monthlyLimit)}. Es un cálculo de Keel; el cobro real lo ves en tu proveedor.")
        }
        Pick("Proveedor", Provider.entries.map { Option(it, it.label) }, form.provider, { form = form.withProvider(it, s.models) }, "provider")
        if (form.provider == Provider.Compatible) {
            TextEntry(
                "Dirección del servicio", form.url, { form = form.copy(url = it) }, "url", placeholder = "https://", error = saving.said(read.urlError), limit = 300, keyboard = URI,
                help = "Solo se admiten los proveedores de la lista. Quien administra Keel puede agregar otros.",
            )
            Suggested(s.allowed.filter { originOf(form.url) != originOf(it) }) { form = form.copy(url = it) }
        }
        TextEntry("Modelo", form.model, { form = form.withModel(it, s.models) }, "model", error = saving.said(read.modelError), limit = 100, keyboard = PLAIN)
        Suggested(s.models.filter { it.provider == form.provider && it.model != form.model }.map { it.model }) { form = form.withModel(it, s.models) }
        SecretEntry(
            "Clave", key, { key = it }, "key", savedText(read.keyState) ?: "La creas en la página de tu proveedor. Se guarda cifrada en tu Keel y no se vuelve a mostrar.", saving.said(read.keyError),
        )
        Check("El modelo entiende fotos", form.reads) { form = form.copy(reads = it) }
        Check("Usar notas de voz", form.listens) { form = form.copy(listens = it) }
        if (form.listens && !read.sameService) SecretEntry(
            "Clave para la voz, de ${hostOf(form.voiceUrl)}", voiceKey, { voiceKey = it }, "voice-key",
            savedText(read.voiceState) ?: "Este proveedor no convierte audio en texto: eso lo hace otro servicio, con su propia clave.", saving.said(read.voiceKeyError),
        )
        TextEntry("Tope al mes, en dólares", form.limit, { form = form.copy(limit = it) }, "limit", help = "Al llegar, tú decides si sigues.", error = saving.said(read.limitError), limit = 13, keyboard = DECIMAL)
        val keep = if (KEEP.any { it.first == form.keep }) KEEP else KEEP + (form.keep to "${form.keep} días")
        Pick("Guardar las conversaciones", keep.map { Option(it.first, it.second) }, form.keep, { form = form.copy(keep = it) }, "keep")
        // Something wrong in there has to be seen.
        val isOpen = showsPrices || saving.said(read.pricesError) != null
        Action(if (isOpen) "Ocultar precios y voz" else "Precios y voz", look = Look.Quiet) { showsPrices = !isOpen }
        if (isOpen) {
            Muted("Sirven para calcular el gasto del mes, en dólares por millón de tokens. Cambian si tu proveedor los cambia.")
            TextEntry("Entrada", form.input, { form = form.copy(input = it) }, "price-input", limit = 13, keyboard = DECIMAL)
            TextEntry("Entrada repetida", form.cached, { form = form.copy(cached = it) }, "price-cached", limit = 13, keyboard = DECIMAL)
            TextEntry("Respuesta", form.output, { form = form.copy(output = it) }, "price-output", limit = 13, keyboard = DECIMAL)
            if (form.listens) {
                TextEntry("Servicio de voz", form.voiceUrl, { form = form.copy(voiceUrl = it) }, "voice-url", limit = 300, keyboard = URI)
                TextEntry("Modelo de voz", form.voiceModel, { form = form.copy(voiceModel = it) }, "voice-model", limit = 100, keyboard = PLAIN)
                TextEntry("Dólares por minuto", form.voicePrice, { form = form.copy(voicePrice = it) }, "voice-price", limit = 13, keyboard = DECIMAL)
            }
            saving.said(read.pricesError)?.let { Problem(it) }
        }
        Check(
            "Acepto que lo que le escriba, las fotos, las notas de voz y las cifras que consulte salgan de Keel hacia ${hostOf(form.url)}${if (form.listens && !read.sameService) " y ${hostOf(form.voiceUrl)}" else ""}.",
            form.accepted, Modifier.testTag("accepted"),
        ) { form = form.copy(accepted = it) }
        saving.said(read.acceptedError)?.let { Problem(it) }
        Muted("Keel guarda las fotos en la conversación y en el movimiento que confirmes, y borra los audios apenas los lee. Oculta los números de tarjeta que escribas, pero en una foto no puede ocultarlos.")
    }
}

@Composable
private fun Suggested(list: List<String>, onPick: (String) -> Unit) {
    if (list.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { list.forEach { Chip(it, on = false) { onPick(it) } } }
}
