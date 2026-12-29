package io.creies.keel.banker.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.banker.domain.Proposal
import io.creies.keel.banker.domain.ProposalStatus
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.capital
import io.creies.keel.core.format.dayName
import io.creies.keel.core.format.format
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.taxName
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.CardNature
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.asTransaction
import io.creies.keel.transactions.domain.formOf
import io.creies.keel.transactions.ui.FileList
import kotlin.math.abs

/** What the assistant understood. Nothing is saved until the user confirms it. */
@Composable
fun ProposalCard(p: Proposal, onChanged: () -> Unit) {
    val session = LocalSession.current
    val model = chatModel()
    val navigator = LocalNavigator.current
    val accounts by session.accounts.collectAsState(null)
    val categories by session.categories.all.collectAsState()
    var busy by remember(p.status) { mutableStateOf(false) }
    val d = p.data
    val account = accounts?.find { it.id == d.accountId }
    val target = accounts?.find { it.id == d.toAccountId }
    val category = categories?.find { it.id == d.categoryId }
    val parent = categories?.find { it.id == category?.parentId }
    val kind = when {
        d.kind != TransactionKind.Transfer && d.amount < 0 -> tr("Devolución")
        d.card?.nature == CardNature.Payment -> tr("Pago de tarjeta")
        else -> d.kind.label
    }

    fun run(f: suspend () -> Unit) {
        busy = true
        session.writer.act(done = {
            busy = false
            onChanged()
        }, f)
    }

    val corner = finish.control
    val open = p.status == ProposalStatus.Open
    Column(
        Modifier.fillMaxWidth().background(palette.sheet, corner).border(finish.border, if (open) palette.border else palette.rule, corner).padding(14.dp).testTag("proposal"),
        Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(kind, fontWeight = Strong)
            Amount(abs(d.amount), account?.currency ?: mainCurrency(), style = MaterialTheme.typography.titleLarge)
        }
        if (d.description.isNotEmpty()) Fact(tr("Descripción"), d.description)
        Fact(if (target != null) tr("Desde") else tr("Cuenta"), account?.name ?: tr("Cuenta archivada"))
        if (target != null) {
            val arrives = d.toAmount?.let { if (LocalHidden.current) tr(", llega otro monto") else ", llegan ${format(it, target.currency)}" }.orEmpty()
            Fact(tr("Hacia"), target.name + arrives)
        }
        if (d.kind != TransactionKind.Transfer) Fact(tr("Categoría"), category?.let { listOfNotNull(parent?.name, it.name).joinToString(", ") } ?: tr("Sin categoría"))
        Fact(tr("Fecha"), if (d.date == today()) tr("Hoy, {date}", "date" to shortDate(d.date)) else dayName(d.date))
        val card = d.card
        if (card != null && (card.nature == CardNature.Purchase || card.nature == CardNature.Advance)) {
            Fact(tr("Cuotas"), installmentsText(card.installments, card.withInterest))
        }
        if (d.chargesGmf) Fact(taxName().capital(), tr("Se suma"))
        if (d.note.isNotEmpty()) Fact(tr("Nota"), d.note)
        if (p.files.isNotEmpty()) {
            Muted(tr("Adjuntos"))
            FileList(p.files)
        }
        if (p.similar.isNotEmpty()) {
            Text(tr("Puede estar repetido. Mismo monto y misma cuenta:"), Modifier.padding(top = 6.dp), fontWeight = Strong)
            p.similar.forEach { Muted("${it.description.ifEmpty { tr("Sin descripción") }}, ${shortDate(it.date)}${if (it.waiting) tr(" (propuesto antes, sin confirmar)") else ""}") }
        }
        if (open) {
            if (p.changesSaved) Muted(tr("Al confirmar, cambia el que ya guardaste."))
            Buttons {
                Action(if (busy) tr("Guardando…") else tr("Confirmar"), Modifier.testTag("confirm"), Look.Strong, !busy) { run { model.confirm(p.id) } }
                Action(tr("Editar"), Modifier.testTag("edit"), enabled = !busy) { navigator.open(Place.Record(formOf(asTransaction(d).copy(files = p.files), proposal = true), SystemClock.elapsedRealtime())) }
                Action(tr("Cancelar"), look = Look.Quiet, enabled = !busy) { run { model.cancel(p.id) } }
            }
        } else {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(p.status.label, Modifier.testTag("status"), fontWeight = Strong)
                if (p.status == ProposalStatus.Confirmed) {
                    Action(if (p.changesSaved) tr("Dejarlo como estaba") else tr("Deshacer"), look = Look.Quiet, enabled = !busy) { run { model.undo(p.id) } }
                }
            }
        }
    }
}

@Composable
fun Fact(name: String, value: String) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        Muted(name, Modifier.width(96.dp).alignByBaseline())
        Text(value, Modifier.weight(1f).alignByBaseline())
    }
}

private fun installmentsText(n: Int, withInterest: Boolean) = when {
    n <= 1 -> "$n"
    withInterest -> tr("{count}, con interés", "count" to n)
    else -> tr("{count}, sin interés", "count" to n)
}
