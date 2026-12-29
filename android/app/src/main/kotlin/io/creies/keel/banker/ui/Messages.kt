package io.creies.keel.banker.ui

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
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.creies.keel.banker.domain.Attachment
import io.creies.keel.banker.domain.ChatMessage
import io.creies.keel.banker.domain.ChatRole
import io.creies.keel.banker.domain.Conversation
import io.creies.keel.banker.domain.MessageStatus
import io.creies.keel.companion.domain.TALL
import io.creies.keel.companion.ui.bankerName
import io.creies.keel.companion.ui.hasCompany
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.effects.breathing
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.usd
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.errorText
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Session
import io.creies.keel.transactions.ui.FileList

/** From the bottom up: the newest is always in sight, also with the keyboard open. */
@Composable
internal fun Messages(chat: Conversation, onChanged: () -> Unit, onRetry: (ChatMessage) -> Unit) {
    val state = rememberLazyListState()
    val last = chat.messages.lastOrNull()
    LaunchedEffect(last?.id, last?.status) { state.animateScrollToItem(0) }
    LazyColumn(
        Modifier.fillMaxSize(), state, PaddingValues(Edge, 12.dp, Edge, 12.dp + if (hasCompany()) TALL.dp else 0.dp),
        reverseLayout = true, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
    ) {
        if (chat.isAnswering) item("thinking") { Muted(tr("Pensando…"), Modifier.breathing().testTag("thinking").semantics { liveRegion = LiveRegionMode.Polite }) }
        items(chat.messages.asReversed(), { it.id }) { m -> Box(Modifier.animateItem()) { Message(m, onChanged) { onRetry(m) } } }
    }
}

@Composable
private fun Message(m: ChatMessage, onChanged: () -> Unit, onRetry: () -> Unit) {
    val banker = bankerName()
    val mine = m.role == ChatRole.User
    // A recording is not kept, nor were the photos before: without them here, there is nothing to send again.
    val canRetry = m.attachment == null || LocalSession.current.sentFiles[m.id] != null || (if (m.attachment == Attachment.Voice) m.text.isNotEmpty() else m.files.isNotEmpty())
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), if (mine) Alignment.End else Alignment.Start) {
        if (m.text.isNotEmpty() || m.attachment != null) {
            val bubble = Modifier.widthIn(max = 300.dp).background(palette.track, finish.bubble).padding(horizontal = 14.dp, vertical = 10.dp)
            Column((if (mine) bubble else Modifier).semantics { contentDescription = if (mine) tr("Tú") else banker.name }) {
                FileList(m.files)
                m.attachment?.takeIf { it == Attachment.Voice || m.files.isEmpty() }?.let { Muted(it.label) }
                if (m.text.isNotEmpty()) SelectionContainer { Text(m.text) }
            }
        }
        if (m.status == MessageStatus.Failed) {
            Problem(m.error?.let(::errorText) ?: tr("No se pudo responder."))
            if (canRetry) Action(tr("Reintentar"), onClick = onRetry) else Muted(tr("Vuelve a enviarla para intentarlo de nuevo."))
        }
        m.proposals.forEach { p -> key(p.id) { ProposalCard(p, onChanged) } }
    }
}

@Composable
internal fun Setup(why: String) {
    val navigator = LocalNavigator.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(why)
        Action(tr("Configurar el Banker"), Modifier.testTag("set-up-banker"), Look.Strong) { navigator.open(Place.SetUpBanker(now())) }
    }
}

@Composable
internal fun Limit(spent: Long, limit: Long, onStatus: () -> Unit) {
    val model = chatModel()
    val session = LocalSession.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tr("Llegaste al tope del mes"), fontWeight = Strong)
        Muted(tr("Llevas {amount} de {amount2}. El resto de Keel sigue igual. El tope se cambia en los ajustes del Banker.", "amount" to usd(spent), "amount2" to usd(limit)))
        Action(tr("Seguir usándolo este mes"), look = Look.Strong) { session.writer.act(done = { onStatus() }) { model.unlock() } }
    }
}

@Composable
internal fun Remove(session: Session, id: String, onClose: () -> Unit, onRemoved: () -> Unit) {
    val model = chatModel()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(tr("Eliminar conversación")) },
        text = { Text(tr("Se borran los mensajes y las propuestas sin confirmar. Los movimientos que confirmaste se quedan. No se puede deshacer.")) },
        confirmButton = {
            Action(tr("Eliminar conversación"), look = Look.Danger) {
                onClose()
                session.writer.act(done = { if (it == null) onRemoved() }) {
                    model.remove(id)
                    session.notices.say(tr("Conversación eliminada"))
                }
            }
        },
        dismissButton = { Action(tr("Volver"), look = Look.Quiet, onClick = onClose) },
    )
}
