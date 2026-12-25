package io.creies.keel.accounts

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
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
import io.creies.keel.api.Account
import io.creies.keel.api.AccountKind
import io.creies.keel.api.Closing
import io.creies.keel.api.Explanation
import io.creies.keel.api.ExplanationReason
import io.creies.keel.api.Filter
import io.creies.keel.api.Reconciliation
import io.creies.keel.api.Transaction
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.TransactionKind
import io.creies.keel.api.TransactionPage
import io.creies.keel.cards.Fact
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Fold
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberDoing
import io.creies.keel.transactions.Buttons
import io.creies.keel.transactions.Form
import io.creies.keel.transactions.formOf
import io.creies.keel.transactions.rememberDescribe
import kotlin.math.abs
import kotlinx.coroutines.delay

/** Half a second without typing before asking. */
private const val PAUSE = 300L

/** What a transaction moves in an account. */
fun amountIn(m: Transaction, account: String): Long = m.entries.filter { it.accountId == account }.sumOf { it.amount }

/** The balance the bank shows. Of what is owed, the debt is typed as positive. */
fun balanceOf(text: String, owes: Boolean): Long? = parseAmount(text)?.let { if (owes) -it else it }

val Account.owes get() = kind == AccountKind.Card || loan == LoanDirection.Borrowed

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

private fun missing(a: Account, amount: Long, date: String, description: String = "", category: String? = null) =
    Form(kind = if (amount < 0) TransactionKind.Expense else TransactionKind.Income, amount = toInput(abs(amount)), account = a.id, date = date, description = description, category = category)

@Composable
private fun Changed(c: Closing, a: Account, onReview: () -> Unit) {
    Sheet(Modifier.padding(bottom = 16.dp)) {
        Problem("El saldo al ${shortDate(c.date)} cambió en ${said(c.change, a.currency)} después de cuadrar la cuenta.")
        c.changed.forEach { Muted("${it.description.ifEmpty { "Sin descripción" }}, ${shortDate(it.date)}${if (it.deleted) " (eliminado)" else ""}") }
        Action("Revisar esa fecha", onClick = onReview)
    }
}

private fun titleOf(e: Explanation) = when (e.reason) {
    ExplanationReason.Duplicate -> "Está dos veces"
    ExplanationReason.Pending -> if (e.ids.size > 1) "El banco quizá no los muestra todavía" else "El banco quizá no lo muestra todavía"
    ExplanationReason.InvertedSign -> "Tiene el signo al revés"
    ExplanationReason.AfterCutoff -> "El banco ya lo contó y aquí tiene una fecha posterior"
    ExplanationReason.MissingGmf -> "Le falta el 4x1000"
    ExplanationReason.MissingRecurring -> "El mes pasado hubo uno igual y este no está"
}

@Composable
private fun Hint(e: Explanation, transactions: List<Transaction>, a: Account, date: String, modifier: Modifier) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val describe = rememberDescribe()
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    val own = e.ids.mapNotNull { id -> transactions.find { it.id == id } }
    val last = own.lastOrNull() ?: return
    fun open() = navigator.open(Place.Record(formOf(last), now()))
    Sheet(modifier.padding(vertical = 6.dp).testTag("hint")) {
        Text(titleOf(e), fontWeight = Strong)
        if (!e.explainsAll) Muted("Explica ${said(e.amount, a.currency)} de la diferencia.")
        own.take(SAMPLE).forEach { m ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Muted("${describe(m).title}, ${shortDate(m.date)}", Modifier.weight(1f))
                Amount(amountIn(m, a.id), a.currency, signed = true, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (own.size > SAMPLE) Muted("y ${own.size - SAMPLE} más")
        when (e.reason) {
            ExplanationReason.Duplicate -> Action("Eliminar el del ${shortDate(last.date)}", enabled = !doing.busy && connection.online) {
                doing.run {
                    session.client.transactions.delete(last.id, last.version)
                    session.notices.say("Movimiento eliminado") {
                        session.client.transactions.restore(last.id)
                        session.notices.say("Movimiento recuperado")
                    }
                }
            }
            ExplanationReason.Pending -> Unit
            ExplanationReason.InvertedSign -> Action("Corregir", onClick = ::open)
            ExplanationReason.AfterCutoff -> Action("Cambiar la fecha", onClick = ::open)
            ExplanationReason.MissingGmf -> Action("Agregar el 4x1000", onClick = ::open)
            ExplanationReason.MissingRecurring -> Action("Registrarlo") {
                navigator.open(Place.Record(missing(a, amountIn(last, a.id), date, last.description, last.entries.firstOrNull()?.categoryId), now()))
            }
        }
    }
}

private const val SAMPLE = 4

/** Those not seen in the bank yet. One touch marks each. */
private fun LazyListScope.unverified(page: TransactionPage, a: Account) {
    val list = page.transactions.filter { it.kind != TransactionKind.Opening }
    item("unverified") {
        val verify = rememberVerify(a)
        Column(Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
            Title("Sin verificar")
            Muted(if (list.isEmpty()) "Todos los movimientos están verificados." else "Marca los que ya viste en el banco.")
            if (list.size > 1) Action("Verificar ${if (page.next != null) "estos ${list.size}" else "todos"}", Modifier.testTag("verify-all"), enabled = verify != null) { verify?.invoke(list) }
        }
    }
    items(list, { "verify ${it.id}" }) { m ->
        val verify = rememberVerify(a)
        val line = rememberDescribe()(m)
        Column(Modifier.animateItem()) {
            Column(Modifier.padding(horizontal = Edge)) { Rule() }
            LineRow(
                Modifier.testTag("verify"), onClick = { verify?.invoke(listOf(m)) }, icon = { Badge(Icons.Check, palette.muted) },
                end = { Amount(amountIn(m, a.id), a.currency, signed = true) },
            ) {
                Text(line.title)
                Muted(shortDate(m.date))
            }
        }
    }
}

/** Empty while it cannot be done. */
@Composable
private fun rememberVerify(a: Account): ((List<Transaction>) -> Unit)? {
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    if (doing.busy || !connection.online) return null
    return { list ->
        doing.run {
            session.client.transactions.verify(a.id, list, true)
            session.notices.say(if (list.size == 1) "Movimiento verificado" else "${pluralize(list.size, "movimiento")} verificados") {
                session.client.transactions.verify(a.id, list, false)
            }
        }
    }
}

@Composable
private fun Closings(closings: List<Closing>, a: Account) {
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    var open by rememberSaveable { mutableStateOf(false) }
    Column {
        Fold("las fechas cuadradas", closings.size, open) { open = it }
        if (open) closings.forEach { c ->
            Column(Modifier.padding(horizontal = Edge)) { Rule() }
            LineRow(end = { Amount(c.balance, a.currency) }) {
                Text(shortDate(c.date))
                if (c.change != 0L) Problem("Cambió después")
                Action("Quitar", look = Look.Quiet, enabled = !doing.busy && connection.online) {
                    doing.run {
                        session.client.accounts.reopenClosing(a.id, c.date)
                        session.notices.say("Cuadre quitado", if (c.change != 0L) null else suspend {
                            session.client.accounts.close(a.id, c.date, c.balance)
                            session.notices.say("Cuadre recuperado")
                        })
                    }
                }
            }
        }
    }
}
