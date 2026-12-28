package io.creies.keel.plugins.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import io.creies.keel.banker.domain.KeyState
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.plugins.domain.PluginKey
import io.creies.keel.session.rememberSaving

/** The key that the site of a plugin asks for. Once saved, nobody sees it again. */
@Composable
internal fun PluginKeyEntry(key: PluginKey, save: suspend (String) -> Unit) {
    val saving = rememberSaving()
    var writing by remember { mutableStateOf(false) }
    // Never kept: it is sent and forgotten.
    var text by remember { mutableStateOf("") }
    fun send(next: String) = saving.save(isReady = true, then = {
        writing = false
        text = ""
    }) { save(next) }
    if (key.state == KeyState.Saved && !writing) {
        Text("${key.label}: guardada y cifrada.")
        Buttons {
            Action("Cambiar la clave", look = Look.Quiet) { writing = true }
            Action("Borrarla", look = Look.Quiet, enabled = !saving.busy) { send("") }
        }
        return
    }
    TextEntry(
        key.label, text, { text = it }, "plugin-key", error = saving.error, limit = 500, look = PasswordVisualTransformation(),
        help = "${if (key.state == KeyState.Unreadable) "La que había no se puede leer: escríbela otra vez. " else ""}Es la clave que te da el sitio. Se guarda cifrada y el plugin no la ve.",
        keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
    )
    Action(if (saving.busy) "Guardando…" else "Guardar la clave", Modifier.testTag("save-plugin-key"), enabled = !saving.busy && text.isNotBlank()) { send(text.trim()) }
}
