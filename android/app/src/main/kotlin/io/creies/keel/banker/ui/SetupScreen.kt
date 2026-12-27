package io.creies.keel.banker.ui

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
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.rememberSaving

private val KEEP = listOf(null to "Siempre", 365 to "Un año", 90 to "90 días", 30 to "30 días")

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
