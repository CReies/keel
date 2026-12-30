package io.creies.keel.transactions.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import io.creies.keel.session.LocalSession
import io.creies.keel.session.screen.WhenEnded
import io.creies.keel.session.screen.screenModel
import io.creies.keel.transactions.domain.EntryRole
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Line
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.describe

/** Chooses an expense or income that is already recorded. */
@Composable
fun MovementPicker(
    kind: TransactionKind, currency: Currency, chosen: String?, onChoose: (Transaction) -> Unit, error: String?,
    /** Whether what was bought with a card also counts. */
    cards: Boolean = false,
) {
    val accounts by LocalSession.current.accounts.collectAsState(null)
    val describe = rememberDescribe()
    val model = screenModel { PickerViewModel(tools) { filter, before -> client.transactions.transactions(filter, before) } }
    val found by model.found.collectAsState()
    val doing by model.state.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    val filter = Filter(text = text.trim(), kind = kind)
    LaunchedEffect(model, filter) { model.look(filter) }
    DisposableEffect(model) { onDispose(model::forget) }
    WhenEnded(model.tasks)
    TextEntry(tr("Buscar el movimiento"), text, { text = it }, "movement-search", error = error)
    val trouble = found.error
    val page = found.page
    when {
        trouble != null && page == null -> {
            Problem(trouble)
            Action(tr("Reintentar"), onClick = model::retry)
        }
        page == null -> Muted(tr("Cargando…"))
        else -> Column(Modifier.selectableGroup()) {
            val list = choosable(page.transactions, accounts.orEmpty(), kind, currency, cards)
            list.forEach { m -> key(m.id) { Choice(describe(m), m.date, m.id == chosen) { onChoose(m) } } }
            if (list.isEmpty()) Muted(tr("No hay movimientos que coincidan."))
            val next = page.next
            if (next != null) Action(tr("Ver más"), look = Look.Quiet, enabled = MORE !in doing.busy) { model.more(filter, next) }
        }
    }
}

/** Those that took money out of an account, or put it in, in that currency. */
internal fun choosable(list: List<Transaction>, accounts: List<Account>, kind: TransactionKind, currency: Currency, cards: Boolean): List<Transaction> {
    val usable = accounts.filter { it.currency == currency && it.kind != AccountKind.Loan && (cards || it.kind != AccountKind.Card) }.mapTo(HashSet()) { it.id }
    return list.filter { m ->
        val main = m.entries.filter { it.role == EntryRole.Main }
        val total = main.sumOf { it.amount } * (if (kind == TransactionKind.Expense) -1 else 1)
        main.firstOrNull()?.accountId in usable && (cards || main.size == 1) && total > 0
    }
}

@Composable
private fun Choice(line: Line, date: String, on: Boolean, onChoose: () -> Unit) {
    val p = palette
    Rule()
    Row(
        Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton, onClick = onChoose).heightIn(min = 56.dp).padding(vertical = 8.dp).testTag("movement"),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Badge(if (on) Icons.Check else Pictures.Receipt, if (on) p.accent else p.muted, solid = on)
        Column(Modifier.weight(1f)) {
            Text(line.title, fontWeight = if (on) Strong else null, maxLines = 2)
            Muted("${shortDate(date)}, ${line.account}")
        }
        Amount(line.amount, line.currency)
    }
}
