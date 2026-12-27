package io.creies.keel.banker.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.creies.keel.bank.domain.Memory
import io.creies.keel.bank.ui.ToExplain
import io.creies.keel.banker.data.Attached
import io.creies.keel.banker.domain.AssistantStatus
import io.creies.keel.banker.domain.ChatMessage
import io.creies.keel.banker.domain.ProposalStatus
import io.creies.keel.companion.domain.Mood
import io.creies.keel.companion.ui.LocalAttendance
import io.creies.keel.companion.ui.bankerName
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.effects.Solid
import io.creies.keel.core.design.effects.below
import io.creies.keel.core.design.effects.solid
import io.creies.keel.core.files.clearOldFiles
import io.creies.keel.core.format.dayOf
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.timeOf
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Millionths of a dollar, as the user reads them. */
fun usd(micros: Long) =
    if (micros in 1..9_999) "menos de 0,01 USD" else "${String.format(Locale.forLanguageTag("es-CO"), "%,.2f", micros / 1e6)} USD"

@Composable
fun BankerScreen(conversation: String?, notice: String? = null) {
    val session = LocalSession.current
    val banker = bankerName()
    val context = LocalContext.current
    val connection by session.connection.state.collectAsState()
    // Another one as soon as this one is used.
    val fresh = rememberSaveable(conversation == null) { newId() }
    val model = chatModel()
    val state by model.state.collectAsState()
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(tries, connection.online) {
        if (connection.online) model.status()
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { clearOldFiles(context) } }
    val s = state.status
    if (s == null) {
        Header(banker.name)
        val why = state.error
        // Without the Banker it can still be recorded by hand.
        val desk by session.inbox.desk.collectAsState()
        if (!connection.online || why != null) desk?.notices?.find { it.id == notice && !it.done }?.let { Column(Modifier.padding(horizontal = Edge)) { ToExplain(it) } }
        when {
            !connection.online -> Empty("${banker.the} necesita conexión. Mientras tanto puedes usar Registrar.")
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
    val banker = bankerName()
    val navigator = LocalNavigator.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val model = chatModel()
    val state by model.chat.collectAsState()
    val shown = state.takeIf { it.id == id }
    val chat = shown?.conversation
    val error = shown?.error
    var round by remember { mutableIntStateOf(0) }
    var removing by remember { mutableStateOf(false) }

    LaunchedEffect(id, exists, online, round) {
        model.open(id)
        if (!exists || !online) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) { model.follow(id, onStatus) }
    }

    val desk by session.inbox.desk.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val notice = desk?.notices?.find { it.id == asked } ?: desk?.notices?.find { it.conversation == id }
    LaunchedEffect(chat, notice) {
        if (notice?.conversation == id) session.bank.follow(notice.id, chat?.messages.orEmpty().flatMap { it.proposals })
    }

    suspend fun say(message: String, text: String, files: Attached) {
        model.say(id, message, text, files, notice, accounts.orEmpty(), desk?.memory ?: Memory())
        // Asks right away, without waiting for its turn.
        if (exists) round++ else navigator.replace(Place.Banker(id, asked))
    }

    fun again(m: ChatMessage) {
        scope.launch {
            try {
                say(m.id, "", session.sentFiles[m.id] ?: Attached())
            } catch (e: ApiError) {
                session.notices.say(e.message.orEmpty())
            }
        }
    }

    if (chat != null) Attend(chat.messages, chat.isAnswering)
    val now = chat
    val why = error
    val missing = why?.code == "conversation_not_found"
    Header(if (exists) now?.title ?: banker.name else banker.name) {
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
            Column(Modifier.solid(Solid.Seat).padding(horizontal = Edge, vertical = 10.dp).padding(bottom = below)) {
                val settings = status.settings
                notice?.takeIf { !it.done }?.let { ToExplain(it) }
                when {
                    !online -> Muted("${banker.the} necesita conexión. Mientras tanto puedes usar Registrar.")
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

/** Tells what is going on to whoever keeps the Banker company. */
@Composable
private fun Attend(messages: List<ChatMessage>, busy: Boolean) {
    val attendance = LocalAttendance.current
    val confirmed = messages.sumOf { m -> m.proposals.count { it.status == ProposalStatus.Confirmed } }
    val asks = messages.lastOrNull()?.proposals.orEmpty().any { it.status == ProposalStatus.Open }
    var before by remember { mutableIntStateOf(confirmed) }
    LaunchedEffect(busy, asks, confirmed) {
        val isHappy = confirmed == before + 1
        before = confirmed
        attendance.mood = if (busy) Mood.Thinking else if (asks) Mood.Asking else if (isHappy) Mood.Happy else Mood.Calm
    }
    DisposableEffect(Unit) { onDispose { attendance.mood = Mood.Calm } }
}

@Composable
private fun Welcome(online: Boolean) {
    val model = chatModel()
    val navigator = LocalNavigator.current
    val list by model.conversations.collectAsState()
    LaunchedEffect(online) { if (online) model.welcome() }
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
