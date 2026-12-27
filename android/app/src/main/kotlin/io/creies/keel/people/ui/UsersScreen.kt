package io.creies.keel.people.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.app.LocalGate
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.ends
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.dayOf
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.people.domain.Invitation
import io.creies.keel.people.domain.User
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.rememberDoing
import io.creies.keel.session.rememberSaving
import io.creies.keel.settings.ui.Part

private fun stateOf(u: User) = when {
    u.admin -> "Administra este Keel"
    !u.active -> "Desactivado, no puede entrar"
    u.invited -> "Falta que use su código"
    else -> "Con acceso"
}

/** Only the administrator gets here. */
@Composable
fun UsersScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    var list by remember { mutableStateOf<List<User>?>(null) }
    val asked = rememberAsked { list = session.client.people.users() }
    Header("Usuarios", onBack = navigator::back)
    val all = list ?: return Unseen(asked)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).ends(32.dp)) {
        Column(Modifier.padding(start = Edge, end = Edge, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
            Muted("Cada persona tiene su propio Keel: sus cuentas, su Banker y su clave. Aquí no ves nada de eso, aunque quien administra el servidor sí puede leer sus archivos.")
            Action("Invitar a alguien", Modifier.fillMaxWidth().testTag("invite"), Look.Strong) { navigator.open(Place.Invite(now())) }
        }
        all.forEach { u ->
            LineRow(
                Modifier.testTag("user"),
                onClick = if (u.admin) null else ({ navigator.open(Place.UserPage(u.id)) }),
                icon = { Badge(Icons.User, if (u.active) palette.accent else palette.muted) },
                end = { if (!u.admin) Icon(Pictures.Next, null, Modifier.size(20.dp), palette.muted) },
            ) {
                Text(u.name, color = if (u.active) palette.ink else palette.muted)
                Muted(stateOf(u))
            }
        }
    }
}

@Composable
fun InviteScreen(place: Place.Invite) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    var name by rememberSaveable { mutableStateOf("") }
    // Not kept with the screen: it is only seen once.
    var invitation by remember { mutableStateOf<Invitation?>(null) }
    invitation?.let { return Code(it) { navigator.leave(place) } }
    FormPage(
        "Invitar a alguien", "Crear el código", navigator::back, { saving.save(name.isNotBlank(), {}) { invitation = session.client.people.invite(name.trim()) } },
        saving.busy, saving.error, isIncomplete = saving.submitted && name.isBlank(), isOffline = !connection.online,
    ) {
        TextEntry(
            "Usuario", name, { name = it }, "invited-name", limit = 40, keyboard = KeyboardOptions(autoCorrectEnabled = false),
            help = "Con ese nombre va a entrar. Después lo puede cambiar.", error = saving.said("Escribe un nombre.".takeIf { name.isBlank() }),
        )
        Muted("Keel te da un código para que se lo pases. Con él crea su contraseña, que tú no ves.")
    }
}

@Composable
fun UserScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    var user by remember { mutableStateOf<User?>(null) }
    var invitation by remember { mutableStateOf<Invitation?>(null) }
    val asked = rememberAsked(id) { user = session.client.people.users().find { it.id == id } ?: throw ApiError(ErrorDetail("user_not_found")) }
    invitation?.let { return Code(it) { invitation = null } }
    val u = user
    Header(u?.name ?: "Usuario", onBack = navigator::back)
    if (u == null) return Unseen(asked)
    val enabled = !doing.busy && connection.online
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).ends(32.dp), Arrangement.spacedBy(28.dp)) {
        Muted(stateOf(u), Modifier.padding(horizontal = Edge))
        if (u.active) Part("Dar un código nuevo") {
            Muted(if (u.invited) "El código anterior deja de servir." else "Si olvidó su contraseña. La actual deja de servir y se cierran sus sesiones; sus finanzas quedan igual.")
            Action("Dar un código nuevo", Modifier.testTag("renew-code"), enabled = enabled) { doing.run { invitation = session.client.people.renewCode(u.id) } }
        }
        Part(if (u.active) "Desactivar" else "Reactivar") {
            Muted(if (u.active) "No podrá entrar y se cierran sus sesiones. Sus finanzas se quedan guardadas por si vuelve." else "Vuelve a entrar con su usuario y encuentra todo como lo dejó.")
            Action(if (u.active) "Desactivar" else "Reactivar", Modifier.testTag("set-active"), if (u.active) Look.Danger else Look.Plain, enabled) {
                doing.run {
                    user = session.client.people.setActive(u.id, !u.active).find { it.id == id }
                    session.notices.say(if (u.active) "${u.name} ya no puede entrar" else "${u.name} puede entrar de nuevo")
                }
            }
        }
    }
}

/** The only time the code is seen. */
@Composable
private fun Code(i: Invitation, onDone: () -> Unit) {
    val session = LocalSession.current
    val gate = LocalGate.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val address = session.address.orEmpty()
    val until = shortDate(dayOf(i.expiresAt))
    val message = "Entra a Keel en $address, toca «Tengo un código» y escribe ${i.code}. Tu usuario es «${i.user.name}». El código sirve una vez, hasta el $until."
    Header(i.user.name)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).ends(32.dp), Arrangement.spacedBy(16.dp)) {
        Text("Pásale este código a ${i.user.name}. No se vuelve a mostrar.", Modifier.padding(horizontal = Edge))
        Sheet {
            // In two halves it is easier to dictate. The spaces do not matter when it is typed.
            SelectionContainer { Text("${i.code.take(5)} ${i.code.drop(5)}", Modifier.testTag("invitation-code"), style = MaterialTheme.typography.displayLarge) }
            Muted("En la web o en la app, toca «Tengo un código» y crea su contraseña. Sirve una vez, hasta el $until.")
        }
        Column(Modifier.padding(horizontal = Edge)) {
            Buttons {
                Action("Compartir", Modifier.testTag("share-code")) {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    gate.isOutOnPurpose = true
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message), null))
                }
                Action("Copiar la invitación", Modifier.testTag("copy-code")) {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    copySecret(context, message)
                }
            }
            Action("Listo", Modifier.fillMaxWidth().testTag("code-done"), Look.Strong, onClick = onDone)
        }
    }
}

/** Android says that it was copied, without showing what. */
private fun copySecret(context: Context, text: String) {
    val clip = ClipData.newPlainText("Invitación", text)
    clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
