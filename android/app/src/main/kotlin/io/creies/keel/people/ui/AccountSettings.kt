package io.creies.keel.people.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Part
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.dayName
import io.creies.keel.core.format.dayOf
import io.creies.keel.core.format.inside
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.language.tr
import io.creies.keel.language.ui.LanguageSettings
import io.creies.keel.login.ui.MIN_PASSWORD
import io.creies.keel.login.ui.PasswordEntry
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.people.domain.Person
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.rememberDoing
import io.creies.keel.session.form.rememberSaving
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.rememberAsked

/** Who is in: the name, the password and where else the account is open. */
@Composable
fun AccountSettings() {
    val navigator = LocalNavigator.current
    val person by LocalSession.current.person.collectAsState()
    person?.let { p -> key(p.name) { Name(p) } }
    Part(tr("Contraseña")) { Action(tr("Cambiar la contraseña"), Modifier.testTag("change-password")) { navigator.open(Place.ChangePassword(now())) } }
    LanguageSettings()
    Sessions()
    Leave()
}

@Composable
private fun Name(person: Person) {
    val model = accountSettingsModel()
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    var name by rememberSaveable { mutableStateOf(person.name) }
    Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(10.dp)) {
        TextEntry(
            tr("Usuario"), name, { name = it }, "my-name", limit = 40, fill = ContentType.Username,
            help = if (person.admin) tr("Con este nombre entras a Keel. Tú lo administras.") else tr("Con este nombre entras a Keel."),
            keyboard = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
        )
        AnimatedVisibility(name.trim() != person.name) {
            Action(if (doing.busy) tr("Guardando…") else tr("Guardar"), Modifier.testTag("save-name"), Look.Strong, !doing.busy && connection.online && name.isNotBlank()) {
                doing.run { model.rename(name) }
            }
        }
    }
}

@Composable
fun ChangePasswordScreen(place: Place.ChangePassword) {
    val model = accountSettingsModel()
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    // Never kept: closing the screen forgets them.
    var current by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    val isReady = current.isNotEmpty() && password.length >= MIN_PASSWORD
    FormPage(
        tr("Cambiar la contraseña"), tr("Cambiar la contraseña"), navigator::back,
        {
            saving.save(isReady, { navigator.leave(place) }) {
                model.changePassword(current, password)
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        PasswordEntry(tr("Contraseña actual"), current, { current = it }, "current-password", visible, error = saving.said(tr("Escribe la que usas hoy.").takeIf { current.isEmpty() }))
        PasswordEntry(tr("Contraseña nueva"), password, { password = it }, "new-password", visible, isNew = true, tried = saving.submitted)
        Check(tr("Mostrar las contraseñas"), visible) { visible = it }
        Muted(tr("Se cierran tus demás sesiones: en esos celulares y navegadores tendrás que entrar de nuevo."))
    }
}

/** The phones and the browsers, this one first: the way out if a phone is lost. */
@Composable
private fun Sessions() {
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    val model = accountSettingsModel()
    val list by model.state.collectAsState()
    val asked = rememberAsked { model.load() }
    Column {
        Part(tr("Dónde está abierta tu cuenta")) {}
        val all = list ?: return@Column Unseen(asked)
        all.sortedByDescending { it.current }.forEach { d ->
            val name = d.name.ifEmpty { tr("Navegador") }
            LineRow(
                Modifier.testTag("session"),
                icon = { Badge(if (d.app) Pictures.Phone else Icons.Browser, palette.accent) },
                end = {
                    if (!d.current) Action(tr("Cerrar"), Modifier.semantics { contentDescription = tr("Cerrar la sesión de {name}", "name" to name) }, Look.Quiet, !doing.busy && connection.online) {
                        doing.run { model.close(d.id) }
                    }
                },
            ) {
                Text(name)
                Muted(if (d.current) tr("Esta sesión") else listOfNotNull(tr("App de Android.").takeIf { d.app }, tr("Último uso: {day}", "day" to dayName(dayOf(d.seenAt)).inside())).joinToString(" "))
            }
        }
        Muted(tr("Si pierdes un celular, cierra aquí su sesión: cuando se conecte, borra lo que tenía guardado y pide la contraseña."), Modifier.padding(horizontal = Edge, vertical = 6.dp))
    }
}

@Composable
private fun Leave() {
    val session = LocalSession.current
    val queued by session.outbox.list.collectAsState()
    val doing = rememberDoing()
    // Those discarded also wait: they are still to be deleted there.
    val waiting = queued.size
    Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(10.dp)) {
        if (waiting > 0) {
            Text(tr("Tienes {count} por enviar. Si cierras sesión, eso se queda en este dispositivo y solo se envía cuando vuelvas a entrar tú.", "count" to pluralize(waiting, "movimiento")))
        }
        Action(if (doing.busy) tr("Cerrando…") else tr("Cerrar sesión"), Modifier.testTag("log-out"), enabled = !doing.busy) { doing.run { session.logOut() } }
    }
}
