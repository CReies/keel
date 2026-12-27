package io.creies.keel.banker

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.creies.keel.api.AssistantStatus
import io.creies.keel.bank.Memory
import io.creies.keel.bank.ToExplain
import io.creies.keel.bank.about
import io.creies.keel.bank.accountOf
import io.creies.keel.banker.data.Attached
import io.creies.keel.banker.domain.Attachment
import io.creies.keel.banker.domain.ChatMessage
import io.creies.keel.banker.domain.ChatRole
import io.creies.keel.banker.domain.Conversation
import io.creies.keel.banker.domain.ConversationSummary
import io.creies.keel.banker.domain.MessageStatus
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.effects.below
import io.creies.keel.core.design.effects.breathing
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.files.clearOldFiles
import io.creies.keel.core.format.dayOf
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.timeOf
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.errorText
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Session
import io.creies.keel.transactions.ui.FileList
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** While it is being answered, and otherwise: only to see what was sent from another device. */
private const val SOON = 1_000L
private const val LATER = 8_000L

/** The recording and photos sent from here, to try again without choosing them again. */
private val sentFiles = HashMap<String, Attached>()

/** Millionths of a dollar, as the user reads them. */
fun usd(micros: Long) =
    if (micros in 1..9_999) "menos de 0,01 USD" else "${String.format(Locale.forLanguageTag("es-CO"), "%,.2f", micros / 1e6)} USD"

@Composable
fun BankerScreen(conversation: String?, notice: String? = null) {
    val session = LocalSession.current
    val context = LocalContext.current
    val connection by session.connection.state.collectAsState()
    // Another one as soon as this one is used.
    val fresh = rememberSaveable(conversation == null) { newId() }
    var status by remember { mutableStateOf<AssistantStatus?>(null) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(tries, connection.online) {
        if (!connection.online) return@LaunchedEffect
        try {
            status = session.client.assistant.assistant()
            error = null
        } catch (e: ApiError) {
            session.forgetIfClosed(e)
            error = e
        }
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { clearOldFiles(context) } }
    val s = status
    if (s == null) {
        Header("Banker")
        val why = error
        // Without the Banker it can still be recorded by hand.
        val desk by session.inbox.desk.collectAsState()
        if (!connection.online || why != null) desk?.notices?.find { it.id == notice && !it.done }?.let { Column(Modifier.padding(horizontal = Edge)) { ToExplain(it) } }
        when {
            !connection.online -> Empty("El Banker necesita conexión. Mientras tanto puedes usar Registrar.")
            why != null -> Empty(why.message.orEmpty(), action = "Reintentar") { tries++ }
            else -> Loading()
        }
        return
    }
    val id = conversation ?: fresh
    key(id) { Chat(id, conversation != null, notice, s, connection.online, onStatus = { tries++ }) }
}

@Composable
private fun Chat(id: String, exists: Boolean, asked: String?, status: AssistantStatus, online: Boolean, onStatus: () -> Unit) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var chat by remember { mutableStateOf<Conversation?>(null) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    var round by remember { mutableIntStateOf(0) }
    var removing by remember { mutableStateOf(false) }

    LaunchedEffect(exists, online, round) {
        if (!exists || !online) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try {
                    val before = chat
                    val now = session.client.assistant.conversation(id)
                    chat = now
                    error = null
                    // What it cost may have reached the limit.
                    if (before?.isAnswering == true && !now.isAnswering) onStatus()
                } catch (e: ApiError) {
                    session.forgetIfClosed(e)
                    error = e
                }
                delay(if (chat?.isAnswering == true) SOON else LATER)
            }
        }
    }

    val desk by session.inbox.desk.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val notice = desk?.notices?.find { it.id == asked } ?: desk?.notices?.find { it.conversation == id }
    LaunchedEffect(chat, notice) {
        if (notice?.conversation == id) session.bank.follow(notice.id, chat?.messages.orEmpty().flatMap { it.proposals })
    }

    suspend fun say(message: String, text: String, files: Attached) {
        if (!files.isEmpty) sentFiles[message] = files
        // Only the first message has to say what it is about.
        val about = notice?.takeIf { !it.done && it.conversation != id }
        val account = about?.movement?.let { accountOf(it.source, accounts.orEmpty(), desk?.memory ?: Memory()) }
        // Linked before sending it: if the user leaves halfway, what comes out of it is not lost.
        if (about != null) withContext(Dispatchers.IO) { session.inbox.link(about.id, id) }
        try {
            chat = session.client.assistant.say(id, message, if (about == null) text else about(about, account, text), files)
        } catch (e: ApiError) {
            if (about != null) withContext(Dispatchers.IO) { session.inbox.link(about.id, about.conversation) }
            throw e
        }
        // Asks right away, without waiting for its turn.
        if (exists) round++ else navigator.replace(Place.Banker(id, asked))
    }

    fun again(m: ChatMessage) {
        scope.launch {
            try {
                say(m.id, "", sentFiles[m.id] ?: Attached())
            } catch (e: ApiError) {
                session.notices.say(e.message.orEmpty())
            }
        }
    }

    val now = chat
    val why = error
    val missing = why?.code == "conversation_not_found"
    Header(if (exists) now?.title ?: "Banker" else "Banker") {
        if (exists) Action("Otras", Modifier.testTag("conversations"), Look.Quiet) { navigator.replace(Place.Banker()) }
        if (exists && now != null) Action("Eliminar", look = Look.Quiet) { removing = true }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                missing -> Empty("Esa conversación ya no existe.", action = "Nueva conversación") { navigator.replace(Place.Banker(null, asked ?: notice?.id)) }
                !exists -> if (status.settings != null) Welcome(online)
                now != null -> Messages(now, onChanged = { round++ }, onRetry = ::again)
                why != null -> Empty(why.message.orEmpty(), action = "Reintentar") { round++ }
                else -> Loading()
            }
        }
        if (!missing) {
            Rule()
            Column(Modifier.padding(horizontal = Edge, vertical = 10.dp).padding(bottom = below)) {
                val settings = status.settings
                notice?.takeIf { !it.done }?.let { ToExplain(it) }
                when {
                    !online -> Muted("El Banker necesita conexión. Mientras tanto puedes usar Registrar.")
                    settings == null -> Setup("El Banker registra gastos por ti a partir de un mensaje, una foto o una nota de voz, y responde preguntas sobre tus finanzas. Se configura con tu propia clave de un proveedor.")
                    !status.ready -> Setup("Falta la clave del proveedor, o se guardó en otra instalación y hay que escribirla de nuevo.")
                    status.stopped -> Limit(status.spent, settings.monthlyLimit, onStatus)
                    else -> Composer(now?.isAnswering == true, settings.readsImages, status.listens, explains = notice?.done == false, ::say)
                }
            }
        }
    }
    if (removing) Remove(session, id, onClose = { removing = false }) { navigator.replace(Place.Banker()) }
}

@Composable
private fun Welcome(online: Boolean) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    var list by remember { mutableStateOf<List<ConversationSummary>>(emptyList()) }
    LaunchedEffect(online) {
        if (!online) return@LaunchedEffect
        try {
            list = session.client.assistant.conversations()
        } catch (e: ApiError) {
            session.forgetIfClosed(e)
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item { Muted("Cuéntale qué compraste, mándale la foto del recibo, si quieres con una nota de voz que la explique, o pregúntale por tus finanzas. Nada se guarda hasta que lo confirmes.", Modifier.padding(horizontal = Edge)) }
        if (list.isNotEmpty()) item { Title("Conversaciones", Modifier.padding(start = Edge, end = Edge, top = 24.dp, bottom = 8.dp)) }
        items(list, { it.id }) { c ->
            Column(Modifier.padding(horizontal = Edge)) { Rule() }
            val day = dayOf(c.updatedAt)
            LineRow(onClick = { navigator.replace(Place.Banker(c.id)) }, end = { Muted(if (day == today()) timeOf(c.updatedAt) else shortDate(day)) }) { Text(c.title, maxLines = 2) }
        }
    }
}

/** From the bottom up: the newest is always in sight, also with the keyboard open. */
@Composable
private fun Messages(chat: Conversation, onChanged: () -> Unit, onRetry: (ChatMessage) -> Unit) {
    val state = rememberLazyListState()
    val last = chat.messages.lastOrNull()
    LaunchedEffect(last?.id, last?.status) { state.animateScrollToItem(0) }
    LazyColumn(
        Modifier.fillMaxSize(), state, PaddingValues(horizontal = Edge, vertical = 12.dp),
        reverseLayout = true, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
    ) {
        if (chat.isAnswering) item("thinking") { Muted("Pensando…", Modifier.breathing().testTag("thinking").semantics { liveRegion = LiveRegionMode.Polite }) }
        items(chat.messages.asReversed(), { it.id }) { m -> Box(Modifier.animateItem()) { Message(m, onChanged) { onRetry(m) } } }
    }
}

@Composable
private fun Message(m: ChatMessage, onChanged: () -> Unit, onRetry: () -> Unit) {
    val mine = m.role == ChatRole.User
    // A recording is not kept, nor were the photos before: without them here, there is nothing to send again.
    val canRetry = m.attachment == null || m.id in sentFiles || (if (m.attachment == Attachment.Voice) m.text.isNotEmpty() else m.files.isNotEmpty())
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), if (mine) Alignment.End else Alignment.Start) {
        if (m.text.isNotEmpty() || m.attachment != null) {
            val bubble = Modifier.widthIn(max = 300.dp).background(palette.track, finish.bubble).padding(horizontal = 14.dp, vertical = 10.dp)
            Column((if (mine) bubble else Modifier).semantics { contentDescription = if (mine) "Tú" else "Banker" }) {
                FileList(m.files)
                m.attachment?.takeIf { it == Attachment.Voice || m.files.isEmpty() }?.let { Muted(it.label) }
                if (m.text.isNotEmpty()) SelectionContainer { Text(m.text) }
            }
        }
        if (m.status == MessageStatus.Failed) {
            Problem(m.error?.let(::errorText) ?: "No se pudo responder.")
            if (canRetry) Action("Reintentar", onClick = onRetry) else Muted("Vuelve a enviarla para intentarlo de nuevo.")
        }
        m.proposals.forEach { p -> key(p.id) { ProposalCard(p, onChanged) } }
    }
}

@Composable
private fun Setup(why: String) {
    val navigator = LocalNavigator.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(why)
        Action("Configurar el Banker", Modifier.testTag("set-up-banker"), Look.Strong) { navigator.open(Place.SetUpBanker(now())) }
    }
}

@Composable
private fun Limit(spent: Long, limit: Long, onStatus: () -> Unit) {
    val session = LocalSession.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Llegaste al tope del mes", fontWeight = Strong)
        Muted("Llevas ${usd(spent)} de ${usd(limit)}. El resto de Keel sigue igual. El tope se cambia en los ajustes del Banker.")
        Action("Seguir usándolo este mes", look = Look.Strong) { session.writer.act(done = { onStatus() }) { session.client.assistant.unlockAssistant() } }
    }
}

@Composable
private fun Remove(session: Session, id: String, onClose: () -> Unit, onRemoved: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Eliminar conversación") },
        text = { Text("Se borran los mensajes y las propuestas sin confirmar. Los movimientos que confirmaste se quedan. No se puede deshacer.") },
        confirmButton = {
            Action("Eliminar conversación", look = Look.Danger) {
                onClose()
                session.writer.act(done = { if (it == null) onRemoved() }) {
                    session.client.assistant.deleteConversation(id)
                    session.notices.say("Conversación eliminada")
                }
            }
        },
        dismissButton = { Action("Volver", look = Look.Quiet, onClick = onClose) },
    )
}
