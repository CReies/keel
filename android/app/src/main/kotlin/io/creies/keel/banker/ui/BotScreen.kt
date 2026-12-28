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
import io.creies.keel.banker.domain.BotService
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
import io.creies.keel.session.screenModel
import kotlinx.coroutines.delay

/** How often it is looked at: what happens in the chat is seen here by itself. */
private const val EVERY = 4_000L

/** The same assistant through the bot of this Keel, which is one for everyone. */
@Composable
fun BotScreen(service: BotService) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val connection by session.connection.state.collectAsState()
    val person by session.person.collectAsState()
    val isAdmin = person?.admin != false
    val doing = rememberDoing()
    val model = screenModel { BotViewModel(client.bot(service), service, notices) }
    val status by model.state.collectAsState()
    var token by remember { mutableStateOf("") }
    var changing by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val asked = rememberAsked { model.refresh() }
    val waits = status?.let { it.token != KeyState.Missing } == true && !doing.busy
    LaunchedEffect(waits, connection.online) {
        while (waits && connection.online) {
            delay(EVERY)
            // A silent look: if it fails, the next one will tell.
            try {
                model.refresh()
            } catch (_: ApiError) {
            }
        }
    }
    Header(service.label, onBack = navigator::back)
    val s = status ?: return Unseen(asked)
    val enabled = !doing.busy && connection.online
    val broken = s.token == KeyState.Unreadable || s.rejected
    val isNew = s.token == KeyState.Missing
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).ends(32.dp).padding(horizontal = Edge), Arrangement.spacedBy(16.dp)) {
        Text("Háblale también desde ${service.label}, por mensaje privado con el bot de este Keel. A cada persona le responde sobre lo suyo. Lo que escribas ahí, las fotos y las notas de voz quedan además en ${service.label}.")
        when {
            isNew -> if (!isAdmin) Muted("Todavía no hay un bot. Lo configura quien administra este Keel.")
            broken && !isAdmin -> Problem("El bot no está funcionando. Avísale a quien administra este Keel.")
            broken -> Problem(if (s.rejected) "${service.label} ya no acepta el token. Escribe uno nuevo." else "El token se guardó en otra instalación: escríbelo de nuevo.")
            else -> Text("${s.botName ?: "El bot"} ${if (s.connected) "está conectado" else "se está conectando"}${s.linked?.let { ". Te responde a ti, $it." } ?: ". Falta que te reconozca."}", fontWeight = Strong)
        }
        if (!broken && s.code != null) Sheet {
            if (s.invite != null && service == BotService.Telegram) {
                Text("Abre el bot en Telegram y toca «Iniciar».")
                Action("Abrir el bot", look = Look.Strong) { context.startActivity(Intent(Intent.ACTION_VIEW, s.invite.toUri())) }
            } else if (s.invite != null) {
                Text("1. Agrega el bot a un servidor tuyo, para poder escribirle. Si ya comparten uno, sáltate este paso.")
                Action("Agregar el bot") { context.startActivity(Intent(Intent.ACTION_VIEW, s.invite.toUri())) }
            }
            Text(if (service == BotService.Telegram) "Si ya habías hablado con él, mándale este código:" else "${if (s.invite != null) "2. " else ""}Mándale este código por mensaje privado:")
            SelectionContainer { Text(s.code, fontWeight = Strong, style = MaterialTheme.typography.headlineSmall) }
            Muted("Sirve durante 15 minutos. A quien lo escriba, el bot le responderá sobre tus finanzas: no lo compartas.")
        }
        if (isAdmin && (isNew || broken || changing)) {
            TextEntry(
                "Token del bot", token, { token = it }, "token", limit = 200, look = PasswordVisualTransformation(),
                keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                help = service.tokenHelp,
            )
            Action(if (doing.busy) "Comprobando…" else "Guardar el bot", Modifier.testTag("save-bot"), Look.Strong, enabled && token.isNotBlank()) {
                doing.run(then = {
                    token = ""
                    changing = false
                }) { model.connect(token) }
            }
        }
        if (!isNew) Buttons {
            if (!broken && s.code == null) Action(if (s.linked != null) "Vincular otra cuenta" else "Vincular mi cuenta", Modifier.testTag("link-${service.path}"), enabled = enabled) { doing.run { model.link() } }
            if (s.linked != null) Action("Desvincular", enabled = enabled) {
                doing.run {
                    model.unlink()
                }
            }
            if (isAdmin && !broken && !changing) Action("Cambiar el token", enabled = enabled) { changing = true }
            if (isAdmin && !removing) Action("Quitar ${service.label}", look = Look.Quiet, enabled = enabled) { removing = true }
        }
        if (isAdmin && !isNew && removing) {
            Text("Keel borra el token y el bot deja de responderles a todos. Las conversaciones y los movimientos se quedan.")
            Buttons {
                Action("Quitar el bot", look = Look.Danger, enabled = enabled) {
                    doing.run(then = { removing = false }) {
                        model.disconnect()
                    }
                }
                Action("No", look = Look.Quiet) { removing = false }
            }
        }
    }
}
