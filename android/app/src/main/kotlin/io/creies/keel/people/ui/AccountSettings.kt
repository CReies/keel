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
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.dayName
import io.creies.keel.core.format.dayOf
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.network.ApiError
import io.creies.keel.login.ui.MIN_PASSWORD
import io.creies.keel.login.ui.PasswordEntry
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.people.domain.Device
import io.creies.keel.people.domain.Person
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.rememberDoing
import io.creies.keel.session.rememberSaving
import io.creies.keel.settings.ui.Part

/** Who is in: the name, the password and where else the account is open. */
@Composable
fun AccountSettings() {
    val navigator = LocalNavigator.current
    val person by LocalSession.current.person.collectAsState()
    person?.let { p -> key(p.name) { Name(p) } }
    Part("Contraseña") { Action("Cambiar la contraseña", Modifier.testTag("change-password")) { navigator.open(Place.ChangePassword(now())) } }
    Sessions()
    Leave()
}

@Composable
private fun Name(person: Person) {
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    var name by rememberSaveable { mutableStateOf(person.name) }
    Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(10.dp)) {
        TextEntry(
            "Usuario", name, { name = it }, "my-name", limit = 40, fill = ContentType.Username,
            help = if (person.admin) "Con este nombre entras a Keel. Tú lo administras." else "Con este nombre entras a Keel.",
            keyboard = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
        )
        AnimatedVisibility(name.trim() != person.name) {
            Action(if (doing.busy) "Guardando…" else "Guardar", Modifier.testTag("save-name"), Look.Strong, !doing.busy && connection.online && name.isNotBlank()) {
                doing.run {
                    val now = session.client.people.rename(name.trim())
                    session.know(now)
                    session.notices.say("Ahora entras como «${now.name}»")
                }
            }
        }
    }
}

@Composable
fun ChangePasswordScreen(place: Place.ChangePassword) {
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
        "Cambiar la contraseña", "Cambiar la contraseña", navigator::back,
        {
            saving.save(isReady, { navigator.leave(place) }) {
                try {
                    session.client.people.changePassword(current, password)
                } catch (e: ApiError) {
                    throw if (e.code == "wrong_password") ApiError(e.code, "Esa no es tu contraseña actual.") else e
                }
                session.notices.say("Contraseña cambiada")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        PasswordEntry("Contraseña actual", current, { current = it }, "current-password", visible, error = saving.said("Escribe la que usas hoy.".takeIf { current.isEmpty() }))
        PasswordEntry("Contraseña nueva", password, { password = it }, "new-password", visible, isNew = true, tried = saving.submitted)
        Check("Mostrar las contraseñas", visible) { visible = it }
        Muted("Se cierran tus demás sesiones: en esos celulares y navegadores tendrás que entrar de nuevo.")
    }
}

/** The phones and the browsers, this one first: the way out if a phone is lost. */
@Composable
private fun Sessions() {
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    var list by remember { mutableStateOf<List<Device>?>(null) }
    val asked = rememberAsked { list = session.client.people.sessions() }
    Column {
        Part("Dónde está abierta tu cuenta") {}
        val all = list ?: return@Column Unseen(asked)
        all.sortedByDescending { it.current }.forEach { d ->
            val name = d.name.ifEmpty { "Navegador" }
            LineRow(
                Modifier.testTag("session"),
                icon = { Badge(if (d.app) Pictures.Phone else Icons.Browser, palette.accent) },
                end = {
                    if (!d.current) Action("Cerrar", Modifier.semantics { contentDescription = "Cerrar la sesión de $name" }, Look.Quiet, !doing.busy && connection.online) {
                        doing.run {
                            list = session.client.people.closeSession(d.id)
                            session.notices.say("Sesión cerrada")
                        }
                    }
                },
            ) {
                Text(name)
                Muted(if (d.current) "Esta sesión" else "${if (d.app) "App de Android. " else ""}Último uso: ${dayName(dayOf(d.seenAt)).lowercase()}")
            }
        }
        Muted("Si pierdes un celular, cierra aquí su sesión: cuando se conecte, borra lo que tenía guardado y pide la contraseña.", Modifier.padding(horizontal = Edge, vertical = 6.dp))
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
            val (stays, leaves) = if (waiting == 1) "se queda" to "se envía" else "se quedan" to "se envían"
            Text("Tienes ${pluralize(waiting, "movimiento")} por enviar. Si cierras sesión, $stays en este celular y solo $leaves cuando vuelvas a entrar tú.")
        }
        Action(if (doing.busy) "Cerrando…" else "Cerrar sesión", Modifier.testTag("log-out"), enabled = !doing.busy) { doing.run { session.logOut() } }
    }
}
