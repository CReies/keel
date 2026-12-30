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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.bank.ui.NoticeText
import io.creies.keel.companion.ui.bankerName
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.files.clearOldFiles
import io.creies.keel.core.format.inside
import io.creies.keel.core.format.newId
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.Outcome
import io.creies.keel.session.screen.screenModel
import io.creies.keel.transactions.data.NewFile
import io.creies.keel.transactions.data.remove
import io.creies.keel.transactions.data.send
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.TransactionKind
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

/** Records a new transaction, edits one or, if it comes from the assistant, confirms it. */
@Composable
fun RecordScreen(first: Form) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val suggestions by session.suggestions.collectAsState()
    val model = screenModel { draft ->
        val writer = RecordWriter({ form, input, added, removed -> send(this, form, input, added, removed) }, { m, isWaiting -> remove(this, m, isWaiting) })
        RecordViewModel(first, accounts, categories.all, this.suggestions, tools, draft, writer, client.rates::rates)
    }
    val state by model.state.collectAsState()
    val rates by model.rates.collectAsState()
    val removing by model.removing.busy.collectAsState()
    // Only if it is still open: saving may end after going back.
    WhenDone(model) { if ((navigator.here as? Place.Record)?.form?.id == first.id) navigator.back() }
    val form = state.form
    val busy = state.attempt.busy || removing.isNotEmpty()
    val queued by session.files.list.collectAsState()
    var added by rememberSaveable(stateSaver = jsonSaver(ListSerializer(NewFile.serializer()))) { mutableStateOf(emptyList()) }
    var removed by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var reading by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val amount = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    val banker = bankerName()
    Header(
        if (form.proposal) tr("Revisar propuesta") else if (form.notice != null) tr("Revisar aviso") else if (form.isNew) tr("Registrar") else tr("Editar {name}", "name" to form.kind.label.inside()),
        onBack = navigator::back, close = true,
    ) {
        if (form.isNew && form.notice == null) Action(banker.to.replaceFirstChar(Char::uppercase), look = Look.Quiet) { navigator.tab(Place.Banker()) }
    }
    val read = state.read ?: return Loading()
    if (read.account == null) return Empty(tr("Para registrar un movimiento necesitas una cuenta."), action = tr("Agregar cuenta"), look = Look.Strong) {
        navigator.replace(Place.EditAccount(newId(), isNew = true, AccountKind.Bank, SystemClock.elapsedRealtime()))
    }

    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { clearOldFiles(context) } }
    LaunchedEffect(Unit) {
        // From a notification the amount is already there.
        if (!form.isNew || form.amount.isNotEmpty()) return@LaunchedEffect
        // Once it is on the screen: before that there is nothing to focus.
        withFrameNanos {}
        amount.requestFocus()
        keyboard?.show()
    }

    fun save() {
        if (read.amountError != null) amount.requestFocus()
        if (!reading) model.save(added, removed)
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(16.dp)) {
            if (form.original?.assistant == true) Muted(tr("Lo propuso el Banker y tú lo confirmaste."))
            first.notice?.let { NoticeText(it, isAccountKnown = first.account != null) }
            Fields(form, { v -> model.edit { v } }, read, suggestions, rates, state.attempt.submitted, amount) {
                val toSend = queued.filter { it.transaction == form.id }.map { it.view }
                Attachments(
                    filesOf(form.original?.files.orEmpty(), toSend, added.map { it.view }, removed),
                    local = { id -> added.find { it.view.id == id }?.let { File(it.path) } ?: session.files.contentOf(id).takeIf { toSend.any { f -> f.id == id } } },
                    reading, onReading = { reading = it },
                    onAdd = { added = added + it },
                    onRemove = { id -> if (added.any { it.view.id == id }) added = added.filter { it.view.id != id } else removed = ArrayList(removed + id) },
                )
            }
        }
        Rule()
        Column(Modifier.padding(horizontal = Edge, vertical = 10.dp), Arrangement.spacedBy(4.dp)) {
            state.attempt.error?.let { Problem(it, Modifier.testTag("error")) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Action(
                    if (busy) tr("Guardando…") else form.kind.label.inside().let { if (form.proposal) tr("Confirmar {name}", "name" to it) else tr("Guardar {name}", "name" to it) },
                    Modifier.weight(1f).testTag("save"), Look.Strong, !busy && !reading, ::save,
                )
                if (!form.isNew && !form.proposal && form.kind != TransactionKind.Opening) {
                    Action(if (form.isWaiting) tr("Descartar") else tr("Eliminar"), look = Look.Danger, enabled = !busy, onClick = model::remove)
                }
            }
        }
    }
}

/** It is saved, and the phone says it, or removed. */
@Composable
private fun WhenDone(model: RecordViewModel, then: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(model) {
        model.submit.outcomes.collect { how ->
            if (how != Outcome.Saved) return@collect
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            then()
        }
    }
    LaunchedEffect(model) { model.removing.ends.collect { if (it.isDone) then() } }
    DisposableEffect(model) {
        onDispose {
            model.submit.leave()
            model.removing.leave()
        }
    }
}
