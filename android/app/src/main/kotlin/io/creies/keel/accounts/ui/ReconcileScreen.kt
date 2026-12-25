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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.Reconciliation
import io.creies.keel.accounts.domain.balanceOf
import io.creies.keel.accounts.domain.owes
import io.creies.keel.cards.Fact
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
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberDoing
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.TransactionPage
import kotlinx.coroutines.delay

/** Half a second without typing before asking. */
private const val PAUSE = 300L

@Composable
fun ReconcileScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val changes by session.sync.changes.collectAsState()
    val doing = rememberDoing()
    val a = accounts?.find { it.id == id }
    Header(a?.let { "Cuadrar ${it.name}" } ?: "Cuadrar", onBack = navigator::back)
    if (a == null) return if (accounts == null) Loading() else Empty("Esa cuenta no existe.")
    var date by rememberSaveable { mutableStateOf(today()) }
    var text by rememberSaveable { mutableStateOf("") }
    val balance = balanceOf(text, a.owes)
    // What was answered, and to what.
    var answer by remember { mutableStateOf<Pair<Pair<String, Long?>, Reconciliation>?>(null) }
    var unverified by remember { mutableStateOf<TransactionPage?>(null) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, date, balance, changes, connection.online, tries) {
        if (!connection.online) return@LaunchedEffect
        if (answer != null && answer?.first != (date to balance)) delay(PAUSE)
        try {
            answer = (date to balance) to session.client.accounts.reconcile(id, date, balance)
            error = null
        } catch (e: ApiError) {
            session.forgetIfClosed(e)
            error = e
        }
    }
    LaunchedEffect(id, changes, connection.online, tries) {
        if (!connection.online) return@LaunchedEffect
        try {
            unverified = session.client.transactions.transactions(Filter(account = id, verified = false), limit = 100)
        } catch (e: ApiError) {
            error = e
        }
    }
    if (!connection.online && answer == null) return Empty("Para cuadrar necesitas conexión con Keel.")
    val r = answer?.second
    if (r == null) return error?.let { Empty(it.message.orEmpty(), action = "Reintentar") { tries++ } } ?: Loading()
    val comparing = answer?.first != (date to balance)
    val difference = r.difference.takeIf { balance != null }
    val matches = !comparing && difference == 0L
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(matches) { if (matches) haptic.performHapticFeedback(HapticFeedbackType.Confirm) }
    Page(Modifier.fillMaxSize().imePadding().testTag("reconcile"), 32.dp) {
        r.closings.firstOrNull()?.takeIf { it.change != 0L }?.let { last ->
            item("changed") {
                Changed(last, a) {
                    date = last.date
                    text = toInput(if (a.owes) -last.balance else last.balance)
                }
            }
        }
        item("form") {
            Column(Modifier.padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(16.dp)) {
                AmountEntry(
                    if (a.owes) "¿Cuánto debes según el banco?" else "¿Cuánto dice el banco?", text, { text = it }, "bank-balance", signed = true, large = true,
                    error = "Ese monto no se puede leer.".takeIf { text.isNotEmpty() && balance == null },
                )
                DateEntry("A la fecha", date, { date = it }, "date", last = today())
            }
        }
        item("verdict") {
            Column(Modifier.padding(top = 10.dp)) {
                Fact("Keel tiene al ${shortDate(date)}", a.currency, r.keelBalance)
                if (balance != null) Column(Modifier.padding(horizontal = Edge).animateContentSize(), Arrangement.spacedBy(8.dp)) {
                    when {
                        comparing -> Muted("Comparando…")
                        difference == 0L -> {
                            Text("Coincide con el banco.", Modifier.testTag("matches"), color = palette.inflow, fontWeight = Strong)
                            if (r.closings.any { it.date == date && it.balance == balance && it.change == 0L }) Muted("Ya está cuadrada a esta fecha.")
                            else Action("Cuadrar al ${shortDate(date)}", Modifier.testTag("close"), Look.Strong, !doing.busy && connection.online) {
                                doing.run {
                                    session.client.accounts.close(id, date, balance)
                                    session.notices.say("Cuenta cuadrada")
                                }
                            }
                        }
                        difference != null -> {
                            Muted("Diferencia")
                            Amount(rolling(difference), a.currency, Modifier.testTag("difference"), signed = true, style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                }
            }
        }
        if (!comparing && difference != null && difference != 0L) {
            item("why") { Text(if (r.explanations.isEmpty()) "Ningún movimiento la explica" else "Puede deberse a esto", Modifier.padding(start = Edge, end = Edge, top = 20.dp, bottom = 4.dp), fontWeight = Strong) }
            items(r.explanations, { "${it.reason} ${it.ids.joinToString()}" }) { Hint(it, r.transactions, a, date, Modifier.animateItem()) }
            item("fix") {
                Column(Modifier.padding(horizontal = Edge, vertical = 8.dp)) {
                    Buttons {
                        Action("Registrar el que falta", Modifier.testTag("record-missing")) { navigator.open(Place.Record(missing(a, difference, date), now())) }
                        Action("Ajustar la diferencia", Modifier.testTag("adjust"), enabled = !doing.busy && connection.online) {
                            doing.run {
                                val m = session.client.transactions.create(TransactionInput(newId(), date, TransactionKind.Adjustment, id, amount = difference, description = "Ajuste al cuadrar"))
                                session.notices.say("Ajuste guardado") {
                                    session.client.transactions.delete(m.id, m.version)
                                    session.notices.say("Ajuste eliminado")
                                }
                            }
                        }
                    }
                    Muted("Un ajuste corrige el saldo y no cuenta como gasto ni como ingreso.")
                }
            }
        }
        unverified?.let { unverified(it, a) }
        if (r.closings.isNotEmpty()) item("closings") { Closings(r.closings, a) }
    }
}
