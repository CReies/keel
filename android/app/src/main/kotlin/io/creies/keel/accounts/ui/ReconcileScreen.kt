package io.creies.keel.accounts.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.Reconciliation
import io.creies.keel.accounts.domain.owes
import io.creies.keel.cards.ui.Fact
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.screen.WhenEnded
import io.creies.keel.session.screen.screenModel
import io.creies.keel.transactions.domain.Filter

@Composable
fun ReconcileScreen(id: String) {
    val navigator = LocalNavigator.current
    val model = screenModel { draft ->
        ReconcileViewModel(
            accounts, id, connection.state, sync.changes, draft, compare = { client.accounts.reconcile(id, it.date, it.balance) },
            askUnverified = { client.transactions.transactions(Filter(account = id, verified = false), limit = 100) }, onFailure = this::forgetIfClosed,
        )
    }
    val tasks = screenModel { ReconcileTasks(id, tools, client.accounts, client.transactions) }
    val state by model.state.collectAsState()
    WhenEnded(tasks.tasks)
    LaunchedEffect(model) { model.watch() }
    val a = state.account
    Header(a?.let { tr("Cuadrar {name}", "name" to it.name) } ?: tr("Cuadrar"), onBack = navigator::back)
    if (a == null) return if (state.isLoading) Loading() else Empty(tr("Esa cuenta no existe."))
    val r = state.answer
    if (r == null) return when {
        !state.isOnline -> Empty(tr("Para cuadrar necesitas conexión con Keel."))
        else -> state.error?.let { Empty(it, action = tr("Reintentar"), onClick = model::retry) } ?: Loading()
    }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state.matches) { if (state.matches) haptic.performHapticFeedback(HapticFeedbackType.Confirm) }
    Compared(a, r, state, model, tasks)
}

@Composable
private fun Compared(a: Account, r: Reconciliation, state: ReconcileState, model: ReconcileViewModel, tasks: ReconcileTasks) {
    val difference = state.difference
    Page(Modifier.fillMaxSize().imePadding().testTag("reconcile"), 32.dp) {
        r.closings.firstOrNull()?.takeIf { it.change != 0L }?.let { last ->
            item("changed") { Changed(last, a) { model.review(last) } }
        }
        item("form") {
            Column(Modifier.padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(16.dp)) {
                AmountEntry(
                    if (a.owes) tr("¿Cuánto debes según el banco?") else tr("¿Cuánto dice el banco?"), state.form.text, model::type, "bank-balance", signed = true, large = true,
                    error = tr("Ese monto no se puede leer.").takeIf { state.form.text.isNotEmpty() && state.question.balance == null },
                    currency = a.currency,
                )
                DateEntry(tr("A la fecha"), state.form.date, model::setDate, "date", last = today())
            }
        }
        val error = state.error
        if (error != null) item("error") { Empty(error, action = tr("Reintentar"), onClick = model::retry) }
        else item("verdict") {
            Column(Modifier.padding(top = 10.dp)) {
                Fact(tr("Keel tiene al {date}", "date" to shortDate(state.form.date)), a.currency, r.keelBalance)
                state.question.balance?.let { Verdict(a, r, state, it, tasks) }
            }
        }
        if (!state.isComparing && difference != null && difference != 0L) {
            item("why") { Text(if (r.explanations.isEmpty()) tr("Ningún movimiento la explica") else tr("Puede deberse a esto"), Modifier.padding(start = Edge, end = Edge, top = 20.dp, bottom = 4.dp), fontWeight = Strong) }
            items(r.explanations, { "${it.reason} ${it.ids.joinToString()}" }) { Hint(it, r.transactions, a, state.form.date, tasks, Modifier.animateItem()) }
            item("fix") { Fix(a, difference, state.form.date, tasks) }
        }
        val unverifiedError = state.unverifiedError
        if (unverifiedError != null) item("unverified-error") { Empty(unverifiedError, action = tr("Reintentar"), onClick = model::retry) }
        else state.unverified?.let { unverified(it, a, tasks) }
        if (r.closings.isNotEmpty()) item("closings") { Closings(r.closings, a, tasks) }
    }
}

@Composable
private fun Verdict(a: Account, r: Reconciliation, state: ReconcileState, balance: Long, tasks: ReconcileTasks) {
    val doing by tasks.state.collectAsState()
    val date = state.form.date
    val difference = state.difference
    Column(Modifier.padding(horizontal = Edge).animateContentSize(), Arrangement.spacedBy(8.dp)) {
        when {
            state.isComparing -> Muted(tr("Comparando…"))
            difference == 0L -> {
                Text(tr("Coincide con el banco."), Modifier.testTag("matches"), color = palette.inflow, fontWeight = Strong)
                if (r.closings.any { it.date == date && it.balance == balance && it.change == 0L }) Muted(tr("Ya está cuadrada a esta fecha."))
                else Action(tr("Cuadrar al {date}", "date" to shortDate(date)), Modifier.testTag("close"), Look.Strong, doing.can(CLOSE, ADJUST)) { tasks.close(date, balance) }
            }
            difference != null -> {
                Muted(tr("Diferencia"))
                Amount(rolling(difference), a.currency, Modifier.testTag("difference"), signed = true, style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}

@Composable
private fun Fix(a: Account, difference: Long, date: String, tasks: ReconcileTasks) {
    val navigator = LocalNavigator.current
    val doing by tasks.state.collectAsState()
    Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
        Buttons {
            Action(tr("Registrar el que falta"), Modifier.testTag("record-missing")) { navigator.open(Place.Record(missing(a, difference, date), now())) }
            Action(tr("Ajustar la diferencia"), Modifier.testTag("adjust"), enabled = doing.can(CLOSE, ADJUST)) { tasks.adjust(date, difference) }
        }
        Muted(tr("Un ajuste corrige el saldo y no cuenta como gasto ni como ingreso."))
    }
}
