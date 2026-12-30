package io.creies.keel.banker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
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
import io.creies.keel.banker.domain.AssistantStatus
import io.creies.keel.banker.domain.KeyState
import io.creies.keel.banker.domain.Provider
import io.creies.keel.banker.domain.SetupForm
import io.creies.keel.banker.domain.SetupReading
import io.creies.keel.banker.domain.formOf
import io.creies.keel.banker.domain.hostOf
import io.creies.keel.banker.domain.originOf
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
import io.creies.keel.core.format.listed
import io.creies.keel.core.format.usd
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.rememberSaving
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.rememberAsked
import io.creies.keel.session.screen.screenModel

private val KEEP = listOf(null to tr("Siempre"), 365 to tr("Un año"), 90 to tr("90 días"), 30 to tr("30 días"))

@Composable
fun SetUpBankerScreen(place: Place.SetUpBanker) {
    val model = screenModel { SetupViewModel(client.assistant, notices) }
    val navigator = LocalNavigator.current
    val status by model.state.collectAsState()
    val asked = rememberAsked { model.load() }
    val s = status
    if (s == null) return Column {
        Header(tr("Banker"), onBack = navigator::back, close = true)
        Unseen(asked)
    }
    SetupFields(place, s, model)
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
    KeyState.Saved -> tr("Ya hay una guardada. Escribe otra solo para cambiarla.")
    KeyState.Unreadable -> tr("La clave se guardó en otra instalación: escríbela de nuevo.")
    KeyState.Missing -> null
}

@Composable
private fun SetupFields(place: Place.SetUpBanker, s: AssistantStatus, model: SetupViewModel) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val was = s.settings
    var form by rememberSaveable(stateSaver = jsonSaver(SetupForm.serializer())) { mutableStateOf(formOf(s)) }
    var key by remember { mutableStateOf("") }
    var voiceKey by remember { mutableStateOf("") }
    var showsPrices by rememberSaveable { mutableStateOf(false) }
    val read = remember(form, key, voiceKey, s) { SetupReading(form, key, voiceKey, s) }
    FormPage(
        tr("Banker"), tr("Guardar"), navigator::back,
        {
            saving.save(read.isReady, { navigator.leave(place) }) {
                model.save(read)
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !read.isReady, isOffline = !connection.online,
    ) {
        if (s.staysHome) Muted(tr("Usas un modelo de tu red: no tiene costo y nada de lo que le escribas sale de ahí.")) else if (was != null) {
            Gauge(if (was.monthlyLimit > 0) (s.spent.toDouble() / was.monthlyLimit).toFloat() else 0f, if (s.stopped) palette.alert else palette.accent, height = 10.dp)
            Muted(tr("Este mes: {usd} de {usd2}. Es un cálculo de Keel; el cobro real lo ves en tu proveedor.", "usd" to usd(s.spent), "usd2" to usd(was.monthlyLimit)))
        }
        Pick(
            tr("Proveedor"), Provider.entries.map { Option<Provider?>(it, it.label) } + Option(null, tr("Modelo local")), form.provider.takeIf { !form.isLocal },
            { form = if (it == null) form.withLocal(s.local) else form.withProvider(it, s.models) }, "provider",
        )
        if (form.isLocal) LocalModel(model, s.local, form.url, saving.said(read.urlError)) { form = form.copy(url = it) }
        else if (form.provider == Provider.Compatible) {
            TextEntry(
                tr("Dirección del servicio"), form.url, { form = form.copy(url = it) }, "url", placeholder = "https://", error = saving.said(read.urlError), limit = 300, keyboard = URI,
                help = tr("Solo se admiten los proveedores de la lista. Quien administra Keel puede agregar otros."),
            )
            Suggested(s.allowed.filter { originOf(form.url) != originOf(it) }) { form = form.copy(url = it) }
        }
        TextEntry(tr("Modelo"), form.model, { form = form.withModel(it, s.models) }, "model", error = saving.said(read.modelError), limit = 100, keyboard = PLAIN)
        Suggested(s.models.filter { it.provider == form.provider && it.model != form.model }.map { it.model }) { form = form.withModel(it, s.models) }
        SecretEntry(
            if (form.isLocal) tr("Clave, si la pide") else tr("Clave"), key, { key = it }, "key",
            savedText(read.keyState) ?: if (form.isLocal) tr("La mayoría de los modelos locales no usa clave.") else tr("La creas en la página de tu proveedor. Se guarda cifrada en tu Keel y no se vuelve a mostrar."),
            saving.said(read.keyError),
        )
        Check(tr("El modelo entiende fotos"), form.reads) { form = form.copy(reads = it) }
        Check(tr("Usar notas de voz"), form.listens) { form = form.copy(listens = it) }
        if (read.asksVoiceKey) SecretEntry(
            tr("Clave para la voz, de {hostOf}", "hostOf" to hostOf(form.voiceUrl)), voiceKey, { voiceKey = it }, "voice-key",
            savedText(read.voiceState) ?: tr("Este proveedor no convierte audio en texto: eso lo hace otro servicio, con su propia clave."), saving.said(read.voiceKeyError),
        )
        if (!read.staysHome) TextEntry(tr("Tope al mes, en dólares"), form.limit, { form = form.copy(limit = it) }, "limit", help = tr("Al llegar, tú decides si sigues."), error = saving.said(read.limitError), limit = 13, keyboard = DECIMAL)
        val keep = if (KEEP.any { it.first == form.keep }) KEEP else KEEP + (form.keep to tr("{day_count} días", "day_count" to form.keep))
        Pick(tr("Guardar las conversaciones"), keep.map { Option(it.first, it.second) }, form.keep, { form = form.copy(keep = it) }, "keep")
        // Something wrong in there has to be seen.
        val isOpen = form.isLocal || showsPrices || saving.said(read.pricesError) != null
        if (!form.isLocal) Action(if (isOpen) tr("Ocultar precios y voz") else tr("Precios y voz"), look = Look.Quiet) { showsPrices = !isOpen }
        if (isOpen) {
            if (!form.isLocal) ModelPrices(form) { form = it }
            if (form.listens) {
                TextEntry(tr("Servicio de voz"), form.voiceUrl, { form = form.copy(voiceUrl = it) }, "voice-url", limit = 300, keyboard = URI)
                TextEntry(tr("Modelo de voz"), form.voiceModel, { form = form.copy(voiceModel = it) }, "voice-model", limit = 100, keyboard = PLAIN)
                if (!read.voiceIsLocal) TextEntry(tr("Dólares por minuto"), form.voicePrice, { form = form.copy(voicePrice = it) }, "voice-price", limit = 13, keyboard = DECIMAL)
            }
            saving.said(read.pricesError)?.let { Problem(it) }
        }
        if (read.staysHome) Text(tr("Nada sale de tu red: lo que le escribas, las fotos y las cifras que consulte van solo a ese modelo."))
        else Check(
            read.leavesTo.toList().listed().let { places ->
                if (form.isLocal) tr("Acepto que las notas de voz salgan de Keel hacia {places}.", "places" to places)
                else tr("Acepto que lo que le escriba, las fotos, las notas de voz y las cifras que consulte salgan de Keel hacia {places}.", "places" to places)
            },
            form.accepted, Modifier.testTag("accepted"),
        ) { form = form.copy(accepted = it) }
        saving.said(read.acceptedError)?.let { Problem(it) }
        Muted(tr("Keel guarda las fotos en la conversación y en el movimiento que confirmes, y borra los audios apenas los lee. Oculta los números de tarjeta que escribas, pero en una foto no puede ocultarlos."))
    }
}

@Composable
private fun ModelPrices(form: SetupForm, onChange: (SetupForm) -> Unit) {
    Muted(tr("Sirven para calcular el gasto del mes, en dólares por millón de tokens. Cambian si tu proveedor los cambia."))
    TextEntry(tr("Entrada"), form.input, { onChange(form.copy(input = it)) }, "price-input", limit = 13, keyboard = DECIMAL)
    TextEntry(tr("Entrada repetida"), form.cached, { onChange(form.copy(cached = it)) }, "price-cached", limit = 13, keyboard = DECIMAL)
    TextEntry(tr("Respuesta"), form.output, { onChange(form.copy(output = it)) }, "price-output", limit = 13, keyboard = DECIMAL)
}

@Composable
private fun Suggested(list: List<String>, onPick: (String) -> Unit) {
    if (list.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { list.forEach { Chip(it, on = false) { onPick(it) } } }
}
