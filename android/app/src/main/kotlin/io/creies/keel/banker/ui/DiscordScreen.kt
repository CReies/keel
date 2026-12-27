package io.creies.keel.banker.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.creies.keel.banker.domain.DiscordStatus
import io.creies.keel.banker.domain.KeyState
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.ends
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.network.ApiError
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.rememberDoing
import kotlinx.coroutines.delay

/** How often it is looked at: what happens in Discord is seen here by itself. */
private const val EVERY = 4_000L

/** The same assistant through the bot of this Keel, which is one for everyone. */
@Composable
fun DiscordScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val connection by session.connection.state.collectAsState()
    val person by session.person.collectAsState()
    val isAdmin = person?.admin != false
    val doing = rememberDoing()
    var status by remember { mutableStateOf<DiscordStatus?>(null) }
    var token by remember { mutableStateOf("") }
    var changing by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val asked = rememberAsked { status = session.client.discord.discord() }
    val waits = status?.let { it.token != KeyState.Missing } == true && !doing.busy
    LaunchedEffect(waits, connection.online) {
        while (waits && connection.online) {
            delay(EVERY)
            // A silent look: if it fails, the next one will tell.
            try {
                status = session.client.discord.discord()
            } catch (_: ApiError) {
            }
        }
    }
    Header("Discord", onBack = navigator::back)
    val s = status ?: return Unseen(asked)
    val enabled = !doing.busy && connection.online
    val broken = s.token == KeyState.Unreadable || s.rejected
    val isNew = s.token == KeyState.Missing
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).ends(32.dp).padding(horizontal = Edge), Arrangement.spacedBy(16.dp)) {
        Text("Háblale también desde Discord, por mensaje privado con el bot de este Keel. A cada persona le responde sobre lo suyo. Lo que escribas ahí, las fotos y las notas de voz quedan además en Discord.")
        when {
            isNew -> if (!isAdmin) Muted("Todavía no hay un bot. Lo configura quien administra este Keel.")
            broken && !isAdmin -> Problem("El bot no está funcionando. Avísale a quien administra este Keel.")
            broken -> Problem(if (s.rejected) "Discord ya no acepta el token. Escribe uno nuevo." else "El token se guardó en otra instalación: escríbelo de nuevo.")
            else -> Text("${s.botName ?: "El bot"} ${if (s.connected) "está conectado" else "se está conectando"}${s.linked?.let { ". Te responde a ti, $it." } ?: ". Falta que te reconozca."}", fontWeight = Strong)
        }
        if (!broken && s.code != null) Sheet {
            if (s.invite != null) {
                Text("1. Agrega el bot a un servidor tuyo, para poder escribirle. Si ya comparten uno, sáltate este paso.")
                Action("Agregar el bot") { context.startActivity(Intent(Intent.ACTION_VIEW, s.invite.toUri())) }
            }
            Text("${if (s.invite != null) "2. " else ""}Mándale este código por mensaje privado:")
            SelectionContainer { Text(s.code, fontWeight = Strong, style = MaterialTheme.typography.headlineSmall) }
            Muted("Sirve durante 15 minutos. A quien lo escriba, el bot le responderá sobre tus finanzas: no lo compartas.")
        }
        if (isAdmin && (isNew || broken || changing)) {
            TextEntry(
                "Token del bot", token, { token = it }, "token", limit = 200, look = PasswordVisualTransformation(),
                keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                help = "Lo da Discord al crear el bot, en su página para desarrolladores. Se guarda cifrado y no se vuelve a mostrar.",
            )
            Action(if (doing.busy) "Comprobando…" else "Guardar el bot", Modifier.testTag("save-bot"), Look.Strong, enabled && token.isNotBlank()) {
                doing.run(then = {
                    token = ""
                    changing = false
                }) { status = session.client.discord.connectDiscord(token.trim()) }
            }
        }
        if (!isNew) Buttons {
            if (!broken && s.code == null) Action(if (s.linked != null) "Vincular otra cuenta" else "Vincular mi cuenta", Modifier.testTag("link-discord"), enabled = enabled) { doing.run { status = session.client.discord.discordCode() } }
            if (s.linked != null) Action("Desvincular", enabled = enabled) {
                doing.run {
                    status = session.client.discord.unlinkDiscord()
                    session.notices.say("El bot ya no te responde")
                }
            }
            if (isAdmin && !broken && !changing) Action("Cambiar el token", enabled = enabled) { changing = true }
            if (isAdmin && !removing) Action("Quitar Discord", look = Look.Quiet, enabled = enabled) { removing = true }
        }
        if (isAdmin && !isNew && removing) {
            Text("Keel borra el token y el bot deja de responderles a todos. Las conversaciones y los movimientos se quedan.")
            Buttons {
                Action("Quitar el bot", look = Look.Danger, enabled = enabled) {
                    doing.run(then = { removing = false }) {
                        status = session.client.discord.disconnectDiscord()
                        session.notices.say("Discord desconectado")
                    }
                }
                Action("No", look = Look.Quiet) { removing = false }
            }
        }
    }
}
