package io.creies.keel.accounts.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.Closing
import io.creies.keel.accounts.domain.Explanation
import io.creies.keel.accounts.domain.ExplanationReason
import io.creies.keel.accounts.domain.amountIn
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Fold
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.toInput
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberDoing
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.TransactionPage
import io.creies.keel.transactions.domain.formOf
import io.creies.keel.transactions.ui.rememberDescribe
import kotlin.math.abs

internal fun missing(a: Account, amount: Long, date: String, description: String = "", category: String? = null) =
    Form(kind = if (amount < 0) TransactionKind.Expense else TransactionKind.Income, amount = toInput(abs(amount)), account = a.id, date = date, description = description, category = category)

@Composable
internal fun Changed(c: Closing, a: Account, onReview: () -> Unit) {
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
internal fun Hint(e: Explanation, transactions: List<Transaction>, a: Account, date: String, modifier: Modifier) {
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
internal fun LazyListScope.unverified(page: TransactionPage, a: Account) {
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
internal fun Closings(closings: List<Closing>, a: Account) {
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
