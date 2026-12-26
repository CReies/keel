@file:OptIn(ExperimentalFoundationApi::class)

package io.creies.keel.transactions.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.api.Candidate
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
import io.creies.keel.core.network.errorText
import io.creies.keel.schedules.answer
import io.creies.keel.schedules.linkTo
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberDoing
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
            Muted(listOfNotNull(date?.let(::shortDate), v.detail, "por el Banker".takeIf { assistant }, pluralize(files, "adjunto").takeIf { files > 0 }).joinToString(", "))
        }
    }
}

@Composable
internal fun WaitingRow(q: Queued, describe: (Transaction) -> Line, onOpen: (Transaction) -> Unit) {
    val session = LocalSession.current
    val files by session.files.list.collectAsState()
    val m = asTransaction(q.input)
    TransactionRow(describe(m), date = m.date, files = countFiles(m, files)) { onOpen(m) }
    q.error?.let { e ->
        Column(Modifier.padding(horizontal = Edge, vertical = 6.dp)) {
            Problem("Keel no lo aceptó. ${errorText(e)}")
            Buttons {
                Action("Corregir") { onOpen(m) }
                Action("Descartar", look = Look.Danger) {
                    session.writer.act { session.outbox.discard(q.id) }
                    session.notices.say("Movimiento descartado")
                }
            }
        }
    }
}

@Composable
internal fun ConflictRow(q: Queued, theirs: Transaction, describe: (Transaction) -> Line) {
    val session = LocalSession.current
    var choosing by remember { mutableStateOf(false) }
    fun choose(text: String, f: suspend () -> Unit) {
        choosing = true
        session.writer.act(done = { error ->
            choosing = false
            if (error == null) session.notices.say(text)
        }, f)
    }
    Column(Modifier.padding(vertical = 6.dp)) {
        Text("Este movimiento se cambió aquí y también desde otro dispositivo. ¿Cuál queda?", Modifier.padding(horizontal = Edge, vertical = 8.dp))
        Muted("En este celular", Modifier.padding(horizontal = Edge))
        TransactionRow(describe(asTransaction(q.input)), date = q.input.date, onClick = null)
        Muted("En Keel", Modifier.padding(horizontal = Edge))
        TransactionRow(describe(theirs), date = theirs.date, onClick = null)
        Column(Modifier.padding(horizontal = Edge)) {
            Buttons {
                Action("Dejar el de este celular", enabled = !choosing) { choose("Quedó el de este celular") { session.outbox.keepMine(q) } }
                Action("Dejar el de Keel", enabled = !choosing) { choose("Quedó el de Keel") { session.outbox.keepTheirs(q) } }
            }
        }
    }
}

/** Confirmed here without a connection, and meanwhile Keel got one that may be the same payment. */
@Composable
internal fun SimilarRow(q: Queued, o: Occurrence, c: Candidate, describe: (Transaction) -> Line) {
    val session = LocalSession.current
    val doing = rememberDoing()
    val line = describe(asTransaction(q.input))
    Column(Modifier.padding(vertical = 6.dp).testTag("similar")) {
        Text("¿Es el mismo pago? Lo confirmaste aquí y a Keel llegó uno parecido.", Modifier.padding(horizontal = Edge, vertical = 8.dp))
        Muted("Lo que confirmaste", Modifier.padding(horizontal = Edge))
        TransactionRow(line, date = q.input.date, onClick = null)
        Muted("Lo que llegó: ${c.description.ifEmpty { "sin descripción" }}, ${said(c.amount, line.currency)}, del ${shortDate(c.date)}.", Modifier.padding(horizontal = Edge))
        Column(Modifier.padding(horizontal = Edge)) {
            Buttons {
                Action("Es el mismo", Modifier.testTag("same"), Look.Strong, !doing.busy) {
                    doing.run {
                        // Asked again: with its price of now it is known whether this is a new one.
                        val s = session.client.schedules.schedule(o.schedule).schedule
                        answer(session, s, o.due, linkTo(s, o.due, c))
                        session.outbox.keepTheirs(q)
                    }
                }
                Action("Son dos pagos", enabled = !doing.busy) { doing.run { session.outbox.keepBoth(q) } }
            }
        }
    }
}
