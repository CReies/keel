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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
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
import io.creies.keel.core.network.ApiError
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberDoing
import io.creies.keel.transactions.domain.EntryRole
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Line
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.TransactionPage
import io.creies.keel.transactions.domain.describe
import kotlinx.coroutines.delay

/** While typing in the search box. */
private const val PAUSE = 300L

/** Chooses an expense or income that is already recorded. */
@Composable
fun MovementPicker(
    kind: TransactionKind, currency: Currency, chosen: String?, onChoose: (Transaction) -> Unit, error: String?,
    /** Whether what was bought with a card also counts. */
    cards: Boolean = false,
) {
    val session = LocalSession.current
    val accounts by session.accounts.collectAsState(null)
    val describe = rememberDescribe()
    var text by rememberSaveable { mutableStateOf("") }
    var page by remember { mutableStateOf<TransactionPage?>(null) }
    var trouble by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    val doing = rememberDoing()
    LaunchedEffect(text.trim(), kind, tries) {
        if (page != null) delay(PAUSE)
        try {
            page = session.client.transactions.transactions(Filter(text = text.trim(), kind = kind))
            trouble = null
        } catch (e: ApiError) {
            trouble = e.message
        }
    }
    val usable = accounts.orEmpty().filter { it.currency == currency && it.kind != AccountKind.Loan && (cards || it.kind != AccountKind.Card) }.mapTo(HashSet()) { it.id }
    val list = page?.transactions.orEmpty().filter { m ->
        val main = m.entries.filter { it.role == EntryRole.Main }
        val total = main.sumOf { it.amount } * (if (kind == TransactionKind.Expense) -1 else 1)
        main.firstOrNull()?.accountId in usable && (cards || main.size == 1) && total > 0
    }
    TextEntry("Buscar el movimiento", text, { text = it }, "movement-search", error = error)
    val now = page
    when {
        trouble != null && now == null -> {
            Problem(trouble.orEmpty())
            Action("Reintentar") { tries++ }
        }
        now == null -> Muted("Cargando…")
        else -> Column(Modifier.selectableGroup()) {
            list.forEach { m -> key(m.id) { Choice(describe(m), m.date, m.id == chosen) { onChoose(m) } } }
            if (list.isEmpty()) Muted("No hay movimientos que coincidan.")
            val next = now.next
            if (next != null) Action("Ver más", look = Look.Quiet, enabled = !doing.busy) {
                doing.run {
                    val more = session.client.transactions.transactions(Filter(text = text.trim(), kind = kind), before = next)
                    if (page?.next == next) page = TransactionPage(now.transactions + more.transactions, more.next)
                }
            }
        }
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
