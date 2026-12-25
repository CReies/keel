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
import androidx.compose.runtime.remember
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
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Outcome
import io.creies.keel.session.screenModel
import io.creies.keel.transactions.data.remove
import io.creies.keel.transactions.data.send
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.TransactionKind

/** Records a new transaction, edits one or, if it comes from the assistant, confirms it. */
@Composable
fun RecordScreen(first: Form, openedAt: Long) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val suggestions by session.suggestions.collectAsState()
    val model = screenModel { draft ->
        val writer = RecordWriter({ form, input -> send(this, form, input) }, { m, isWaiting -> remove(this, m, isWaiting) }) { device.setRecordedIn(SystemClock.elapsedRealtime() - openedAt) }
        RecordViewModel(first, accounts, categories.all, this.suggestions, tools, draft, writer, client.rates::rates)
    }
    val state by model.state.collectAsState()
    val rates by model.rates.collectAsState()
    val removing by model.removing.busy.collectAsState()
    // Only if it is still open: saving may end after going back.
    WhenDone(model) { if ((navigator.here as? Place.Record)?.form?.id == first.id) navigator.back() }
    val form = state.form
    val busy = state.attempt.busy || removing.isNotEmpty()
    val amount = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    Header(
        if (form.proposal) "Revisar propuesta" else if (form.notice != null) "Revisar aviso" else if (form.isNew) "Registrar" else "Editar ${form.kind.label.lowercase()}",
        onBack = navigator::back, close = true,
    ) {
        if (form.isNew && form.notice == null) Action("Al Banker", look = Look.Quiet) { navigator.tab(Place.Banker()) }
    }
    val read = state.read ?: return Loading()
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

    fun save() {
        if (read.amountError != null) amount.requestFocus()
        model.save()
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(16.dp)) {
            if (form.original?.assistant == true) Muted("Lo propuso el Banker y tú lo confirmaste.")
            first.notice?.let { NoticeText(it, isAccountKnown = first.account != null) }
            Fields(form, { v -> model.edit { v } }, read, suggestions, rates, state.attempt.submitted, amount)
        }
        Rule()
        Column(Modifier.padding(horizontal = Edge, vertical = 10.dp), Arrangement.spacedBy(4.dp)) {
            state.attempt.error?.let { Problem(it, Modifier.testTag("error")) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Action(
                    if (busy) "Guardando…" else "${if (form.proposal) "Confirmar" else "Guardar"} ${form.kind.label.lowercase()}",
                    Modifier.weight(1f).testTag("save"), Look.Strong, !busy, ::save,
                )
                if (!form.isNew && !form.proposal && form.kind != TransactionKind.Opening) {
                    Action(if (form.isWaiting) "Descartar" else "Eliminar", look = Look.Danger, enabled = !busy, onClick = model::remove)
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
