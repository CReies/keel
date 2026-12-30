package io.creies.keel.banker.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import io.creies.keel.banker.domain.hostOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.rememberDoing

/** Which model of the network is used. The administrator says which ones there are. */
@Composable
fun LocalModel(model: SetupViewModel, urls: List<String>, chosen: String, error: String?, onPick: (String) -> Unit) {
    val person by LocalSession.current.person.collectAsState()
    val isAdmin = person?.admin != false
    if (urls.isNotEmpty()) {
        val options = if (chosen in urls) urls else listOf(chosen) + urls
        Pick(tr("Dirección del modelo"), options.map { Option(it, it.ifEmpty { tr("Elige una") }) }, chosen, onPick, "local-url", error = error)
    } else {
        Muted(if (isAdmin) tr("Agrega la dirección del equipo donde corre el modelo.") else tr("Todavía no hay modelos locales. Los agrega quien administra este Keel."))
        error?.let { Problem(it) }
    }
    if (isAdmin) Added(model, onPick)
}

@Composable
private fun Added(model: SetupViewModel, onPick: (String) -> Unit) {
    val doing = rememberDoing()
    val added by model.added.collectAsState()
    var url by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) {
        // Without them the rest of the form still works.
        try {
            model.loadServices()
        } catch (_: ApiError) {
        }
    }
    val list = added ?: return
    list.forEach {
        Text(it)
        Action(tr("Quitar {hostOf}", "hostOf" to hostOf(it)), look = Look.Quiet, enabled = !doing.busy) { doing.run { model.saveServices(list - it) } }
    }
    TextEntry(
        tr("Nueva dirección"), url, { url = it }, "new-local", placeholder = "http://", limit = 200,
        help = tr("Solo de tu red. Por ejemplo, http://192.168.1.5:11434 si usas Ollama. La puede usar cualquier persona de este Keel."),
        keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
    )
    Action(tr("Agregar dirección"), Modifier.testTag("add-local"), enabled = url.isNotBlank() && !doing.busy) {
        doing.run(then = { url = "" }) { model.saveServices(list + url.trim())?.let(onPick) }
    }
}
