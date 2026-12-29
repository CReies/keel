@file:OptIn(ExperimentalFoundationApi::class)

package io.creies.keel.transactions.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.categories.ui.MarkBadge
import io.creies.keel.categories.ui.marksOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.errorText
import io.creies.keel.schedules.domain.Candidate
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.Line
import io.creies.keel.transactions.domain.Occurrence
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.asTransaction
import io.creies.keel.transactions.domain.describe

@Composable
internal fun TransactionRow(v: Line, modifier: Modifier = Modifier, assistant: Boolean = false, date: String? = null, files: Int = 0, onClick: (() -> Unit)?) {
    val categories by LocalSession.current.categories.all.collectAsState()
    val marks = remember(categories) { marksOf(categories.orEmpty()) }
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(
            onClick = onClick,
            icon = {
                MarkBadge(
                    marks[v.categoryId],
                    fallback = when {
                        v.kind == TransactionKind.Transfer -> Pictures.Transfer
                        !v.kind.hasCategory -> Pictures.Balance
                        else -> Pictures.Tag
                    },
                )
            },
            end = { Amount(v.amount, v.currency, signed = v.signed, color = if (v.signed && v.amount > 0) palette.inflow else palette.ink) },
        ) {
            Text(v.title, maxLines = 2)
            Muted(listOfNotNull(date?.let(::shortDate), v.detail, tr("por el Banker").takeIf { assistant }, pluralize(files, "adjunto").takeIf { files > 0 }).joinToString(", "))
        }
    }
}

@Composable
internal fun WaitingRow(q: Queued, model: QueuedViewModel, describe: (Transaction) -> Line, onOpen: (Transaction) -> Unit) {
    val files by LocalSession.current.files.list.collectAsState()
    val m = asTransaction(q.input)
    TransactionRow(describe(m), date = m.date, files = countFiles(m, files)) { onOpen(m) }
    q.error?.let { e ->
        Column(Modifier.padding(horizontal = Edge, vertical = 6.dp)) {
            Problem(tr("Keel no lo aceptó. {errorText}", "errorText" to errorText(e)))
            Buttons {
                Action(tr("Corregir")) { onOpen(m) }
                Action(tr("Descartar"), look = Look.Danger) { model.discard(q) }
            }
        }
    }
}

@Composable
internal fun ConflictRow(q: Queued, theirs: Transaction, model: QueuedViewModel, describe: (Transaction) -> Line) {
    val choosing by model.choices.busy.collectAsState()
    val enabled = q.id !in choosing
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(tr("Este movimiento se cambió aquí y también desde otro dispositivo. ¿Cuál queda?"), Modifier.padding(horizontal = Edge, vertical = 8.dp))
        Muted(tr("En este celular"), Modifier.padding(horizontal = Edge))
        TransactionRow(describe(asTransaction(q.input)), date = q.input.date, onClick = null)
        Muted(tr("En Keel"), Modifier.padding(horizontal = Edge))
        TransactionRow(describe(theirs), date = theirs.date, onClick = null)
        Column(Modifier.padding(horizontal = Edge)) {
            Buttons {
                Action(tr("Dejar el de este celular"), enabled = enabled) { model.keepMine(q) }
                Action(tr("Dejar el de Keel"), enabled = enabled) { model.keepTheirs(q) }
            }
        }
    }
}

/** Confirmed here without a connection, and meanwhile Keel got one that may be the same payment. */
@Composable
internal fun SimilarRow(q: Queued, o: Occurrence, c: Candidate, model: QueuedViewModel, describe: (Transaction) -> Line) {
    val doing by model.state.collectAsState()
    val enabled = q.id !in doing.busy
    val line = describe(asTransaction(q.input))
    Column(Modifier.padding(vertical = 6.dp).testTag("similar")) {
        Text(tr("¿Es el mismo pago? Lo confirmaste aquí y a Keel llegó uno parecido."), Modifier.padding(horizontal = Edge, vertical = 8.dp))
        Muted(tr("Lo que confirmaste"), Modifier.padding(horizontal = Edge))
        TransactionRow(line, date = q.input.date, onClick = null)
        Muted(tr("Lo que llegó: {value}, {value2}, del {date}.", "value" to c.description.ifEmpty { tr("sin descripción") }, "value2" to said(c.amount, line.currency), "date" to shortDate(c.date)), Modifier.padding(horizontal = Edge))
        Column(Modifier.padding(horizontal = Edge)) {
            Buttons {
                Action(tr("Es el mismo"), Modifier.testTag("same"), Look.Strong, enabled) { model.link(q, o, c) }
                Action(tr("Son dos pagos"), enabled = enabled) { model.keepBoth(q) }
            }
        }
    }
}
