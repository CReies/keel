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
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.taxName
import io.creies.keel.core.format.toInput
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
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
        Problem(tr("El saldo al {date} cambió en {amount} después de cuadrar la cuenta.", "date" to shortDate(c.date), "amount" to said(c.change, a.currency)))
        c.changed.forEach { Muted("${it.description.ifEmpty { tr("Sin descripción") }}, ${shortDate(it.date)}${if (it.deleted) " (${tr("eliminado")})" else ""}") }
        Action(tr("Revisar esa fecha"), onClick = onReview)
    }
}

private fun titleOf(e: Explanation) = when (e.reason) {
    ExplanationReason.Duplicate -> tr("Está dos veces")
    ExplanationReason.Pending -> if (e.ids.size > 1) tr("El banco quizá no los muestra todavía") else tr("El banco quizá no lo muestra todavía")
    ExplanationReason.InvertedSign -> tr("Tiene el signo al revés")
    ExplanationReason.AfterCutoff -> tr("El banco ya lo contó y aquí tiene una fecha posterior")
    ExplanationReason.MissingGmf -> tr("Le falta el {taxName}", "taxName" to taxName())
    ExplanationReason.MissingRecurring -> tr("El mes pasado hubo uno igual y este no está")
}

@Composable
internal fun Hint(e: Explanation, transactions: List<Transaction>, a: Account, date: String, tasks: ReconcileTasks, modifier: Modifier) {
    val navigator = LocalNavigator.current
    val describe = rememberDescribe()
    val doing by tasks.state.collectAsState()
    val own = e.ids.mapNotNull { id -> transactions.find { it.id == id } }
    val last = own.lastOrNull() ?: return
    fun open() = navigator.open(Place.Record(formOf(last), now()))
    Sheet(modifier.padding(vertical = 6.dp).testTag("hint")) {
        Text(titleOf(e), fontWeight = Strong)
        if (!e.explainsAll) Muted(tr("Explica {amount} de la diferencia.", "amount" to said(e.amount, a.currency)))
        own.take(SAMPLE).forEach { m ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Muted("${describe(m).title}, ${shortDate(m.date)}", Modifier.weight(1f))
                Amount(amountIn(m, a.id), a.currency, signed = true, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (own.size > SAMPLE) Muted(tr("y {value} más", "value" to own.size - SAMPLE))
        when (e.reason) {
            ExplanationReason.Duplicate -> Action(tr("Eliminar el del {date}", "date" to shortDate(last.date)), enabled = doing.can(deleting(last))) { tasks.delete(last) }
            ExplanationReason.Pending -> Unit
            ExplanationReason.InvertedSign -> Action(tr("Corregir"), onClick = ::open)
            ExplanationReason.AfterCutoff -> Action(tr("Cambiar la fecha"), onClick = ::open)
            ExplanationReason.MissingGmf -> Action(tr("Agregar el {taxName}", "taxName" to taxName()), onClick = ::open)
            ExplanationReason.MissingRecurring -> Action(tr("Registrarlo")) {
                navigator.open(Place.Record(missing(a, amountIn(last, a.id), date, last.description, last.entries.firstOrNull()?.categoryId), now()))
            }
        }
    }
}

private const val SAMPLE = 4

/** Those not seen in the bank yet. One touch marks each. */
internal fun LazyListScope.unverified(page: TransactionPage, a: Account, tasks: ReconcileTasks) {
    val list = page.transactions.filter { it.kind != TransactionKind.Opening }
    item("unverified") {
        val doing by tasks.state.collectAsState()
        Column(Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
            Title(tr("Sin verificar"))
            Muted(if (list.isEmpty()) tr("Todos los movimientos están verificados.") else tr("Marca los que ya viste en el banco."))
            if (list.size > 1) Action(if (page.next != null) tr("Verificar estos {count}", "count" to list.size) else tr("Verificar todos"), Modifier.testTag("verify-all"), enabled = doing.can(VERIFY_ALL)) { tasks.verify(VERIFY_ALL, list) }
        }
    }
    items(list, { "verify ${it.id}" }) { m ->
        val doing by tasks.state.collectAsState()
        val line = rememberDescribe()(m)
        Column(Modifier.animateItem()) {
            Column(Modifier.padding(horizontal = Edge)) { Rule() }
            LineRow(
                Modifier.testTag("verify"), onClick = { if (doing.can(verifying(m))) tasks.verify(verifying(m), listOf(m)) }, icon = { Badge(Icons.Check, palette.muted) },
                end = { Amount(amountIn(m, a.id), a.currency, signed = true) },
            ) {
                Text(line.title)
                Muted(shortDate(m.date))
            }
        }
    }
}

@Composable
internal fun Closings(closings: List<Closing>, a: Account, tasks: ReconcileTasks) {
    val doing by tasks.state.collectAsState()
    var open by rememberSaveable { mutableStateOf(false) }
    Column {
        Fold(tr("Ver las fechas cuadradas ({count})", "count" to closings.size), tr("Ocultar las fechas cuadradas ({count})", "count" to closings.size), open) { open = it }
        if (open) closings.forEach { c ->
            Column(Modifier.padding(horizontal = Edge)) { Rule() }
            LineRow(end = { Amount(c.balance, a.currency) }) {
                Text(shortDate(c.date))
                if (c.change != 0L) Problem(tr("Cambió después"))
                Action(tr("Quitar"), look = Look.Quiet, enabled = doing.can(REOPEN)) { tasks.reopen(c) }
            }
        }
    }
}
