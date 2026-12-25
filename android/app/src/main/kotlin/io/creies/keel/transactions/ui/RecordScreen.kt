@file:OptIn(ExperimentalLayoutApi::class)

package io.creies.keel.transactions.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.bank.NoticeText
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.format.newId
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Session
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.Reading
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind

private val SAVED = mapOf(
    TransactionKind.Expense to "Gasto guardado",
    TransactionKind.Income to "Ingreso guardado",
    TransactionKind.Transfer to "Transferencia guardada",
    TransactionKind.Adjustment to "Ajuste guardado",
    TransactionKind.Opening to "Saldo inicial guardado",
)

const val HERE = "Guardado en este celular. Se envía cuando haya conexión"

/** Records a new transaction, edits one or, if it comes from the assistant, confirms it. */
@Composable
fun RecordScreen(first: Form, openedAt: Long) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val accounts by session.accounts.collectAsState(null)
    val categories by session.categories.all.collectAsState()
    val suggestions by session.suggestions.collectAsState()
    var form by rememberSaveable(stateSaver = jsonSaver(Form.serializer())) { mutableStateOf(first) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val amount = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current

    Header(
        if (form.proposal) "Revisar propuesta" else if (form.notice != null) "Revisar aviso" else if (form.isNew) "Registrar" else "Editar ${form.kind.label.lowercase()}",
        onBack = navigator::back, close = true,
    ) {
        if (form.isNew && form.notice == null) Action("Al Banker", look = Look.Quiet) { navigator.tab(Place.Banker()) }
    }
    val all = accounts ?: return Loading()
    val read = remember(form, all, categories, suggestions) { Reading(form, all, categories.orEmpty(), suggestions) }
    if (read.account == null) return Empty("Para registrar un movimiento necesitas una cuenta.", action = "Agregar cuenta", look = Look.Strong) {
        navigator.replace(Place.EditAccount(newId(), isNew = true, AccountKind.Bank, SystemClock.elapsedRealtime()))
    }

    LaunchedEffect(Unit) {
        // From a notification the amount is already there.
        if (!form.isNew || form.amount.isNotEmpty()) return@LaunchedEffect
        // Once it is on the screen: before that there is nothing to focus.
        withFrameNanos {}
        amount.requestFocus()
        keyboard?.show()
    }

    fun leave() {
        // Only if it is still open: saving may end after going back.
        if ((navigator.here as? Place.Record)?.form?.id == first.id) navigator.back()
    }

    fun save() {
        submitted = true
        if (read.amountError != null) amount.requestFocus()
        if (!read.isReady || saving) return
        val input = read.input()
        if (form.isNew && form.notice == null && form.kind == TransactionKind.Expense) session.device.setRecordedIn(SystemClock.elapsedRealtime() - openedAt)
        saving = true
        error = null
        session.writer.act(done = { why ->
            saving = false
            error = why
            if (why == null) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                leave()
            }
        }) { send(session, form, input) }
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(16.dp)) {
            if (form.original?.assistant == true) Muted("Lo propuso el Banker y tú lo confirmaste.")
            first.notice?.let { NoticeText(it, isAccountKnown = first.account != null) }
            Fields(form, { form = it }, read, suggestions, submitted, amount)
        }
        Rule()
        Column(Modifier.padding(horizontal = Edge, vertical = 10.dp), Arrangement.spacedBy(4.dp)) {
            error?.let { Problem(it, Modifier.testTag("error")) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Action(
                    if (saving) "Guardando…" else "${if (form.proposal) "Confirmar" else "Guardar"} ${form.kind.label.lowercase()}",
                    Modifier.weight(1f).testTag("save"), Look.Strong, !saving, ::save,
                )
                if (!form.isNew && !form.proposal && form.kind != TransactionKind.Opening) {
                    Action(if (form.isWaiting) "Descartar" else "Eliminar", look = Look.Danger, enabled = !saving) {
                        saving = true
                        session.writer.act(done = { why ->
                            saving = false
                            if (why == null) leave()
                        }) { remove(session, form.original!!, form.isWaiting) }
                    }
                }
            }
        }
    }
}

private suspend fun send(session: Session, form: Form, input: TransactionInput) {
    val said = SAVED.getValue(input.kind)
    val original = form.original
    when {
        form.proposal -> {
            session.client.assistant.confirm(input.id, input)
            session.notices.say(said)
        }
        form.isWaiting -> {
            session.outbox.rewrite(input)
            session.notices.say(HERE)
        }
        original != null -> {
            session.client.transactions.replace(input, original.version)
            session.notices.say(said)
        }
        else -> record(session, input, form.notice)
    }
}

/** A new one, that can be undone. If it comes from a notification of the bank, undoing it leaves it to be reviewed again. */
suspend fun record(session: Session, input: TransactionInput, notice: String? = null) {
    val saved = session.outbox.record(input)
    val next = notice?.let { session.bank.settle(it, input) }
    session.notices.say(listOfNotNull(if (saved != null) SAVED.getValue(input.kind) else HERE, next).joinToString(". ")) {
        if (saved != null) session.client.transactions.delete(saved.id, saved.version) else session.outbox.takeBack(input)
        if (notice != null) session.inbox.reopen(notice)
        session.notices.say("${input.kind.label} sin guardar")
    }
}

private suspend fun remove(session: Session, m: Transaction, waiting: Boolean) {
    if (waiting) {
        session.outbox.discard(m.id)
        session.notices.say("Movimiento descartado")
        return
    }
    session.client.transactions.delete(m.id, m.version)
    session.notices.say("Movimiento eliminado") {
        session.client.transactions.restore(m.id)
        session.notices.say("Movimiento recuperado")
    }
}
