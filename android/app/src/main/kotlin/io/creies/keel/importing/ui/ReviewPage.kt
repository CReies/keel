package io.creies.keel.importing.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.importing.domain.Comparison
import io.creies.keel.importing.domain.StatementRow
import io.creies.keel.importing.domain.key
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession

/** What Keel would do, asked again with each change. Meanwhile, the last answer stays. */
class Preview<T>(val value: T?, val error: ApiError?, val isStale: Boolean, val retry: () -> Unit)

@Composable
fun <T> rememberPreview(key: Any?, ask: suspend () -> T): Preview<T> {
    val session = LocalSession.current
    var answer by remember { mutableStateOf<Pair<Any?, T>?>(null) }
    var error by remember { mutableStateOf<ApiError?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(key, tries) {
        error = null
        try {
            answer = key to ask()
        } catch (e: ApiError) {
            session.forgetIfClosed(e)
            error = e
        }
    }
    return Preview(answer?.second, error, answer == null || answer?.first != key) { tries++ }
}

/** The review and, always in sight, what confirming it does. */
@Composable
fun ReviewPage(footer: @Composable (() -> Unit)?, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding()) {
        Page(Modifier.weight(1f).fillMaxWidth().testTag("review"), 24.dp, content = content)
        if (footer != null) {
            Rule()
            Column(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 10.dp), Arrangement.spacedBy(6.dp)) { footer() }
        }
    }
}

@Composable
fun ImportFooter(included: Int, busy: Boolean, blockedBy: String? = null, error: String? = null, onImport: () -> Unit) {
    if (error != null) Problem(error) else if (blockedBy != null) Muted(blockedBy)
    Action(
        if (busy) tr("Un momento…") else if (included > 0) tr("Importar {count}", "count" to pluralize(included, "movimiento")) else tr("Confirmar"), Modifier.fillMaxWidth().testTag("import-now"),
        Look.Strong, !busy && blockedBy == null, onImport,
    )
}

/** Those already open. Opening one leaves the rest as they were. */
@Composable
fun rememberOpen(first: Set<String> = emptySet()): MutableState<Set<String>> = rememberSaveable(stateSaver = listSaver({ it.toList() }, { it.toSet() })) { mutableStateOf(first) }

private const val STEP = 50

/** A group that opens under its name. It shows the first ones and lets the rest be asked for. */
fun <T> LazyListScope.group(id: String, title: String, items: List<T>, open: MutableState<Set<String>>, row: @Composable (T) -> Unit) {
    if (items.isEmpty()) return
    val isOpen = id in open.value
    val showsAll = "$id all" in open.value
    fun flip(key: String) {
        open.value = if (key in open.value) open.value - key else open.value + key
    }
    item("group $id") {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(Modifier.testTag("group"), onClick = { flip(id) }, end = { Muted("${items.size}") }) { Text("${if (isOpen) tr("Ocultar") else tr("Ver")}: ${title.replaceFirstChar(Char::lowercase)}") }
    }
    if (!isOpen) return
    items(if (showsAll) items else items.take(STEP)) { row(it) }
    if (!showsAll && items.size > STEP) item("more $id") { Action(tr("Ver los {count}", "count" to items.size), Modifier.padding(start = 10.dp), Look.Quiet) { flip("$id all") } }
}

@Composable
fun RowLine(r: StatementRow, currency: Currency, note: String = "", end: @Composable (() -> Unit)? = null) = LineRow(end = {
    Column(horizontalAlignment = Alignment.End) {
        Amount(r.amount, currency, signed = true)
        end?.invoke()
    }
}) {
    Text(r.description.ifEmpty { tr("Sin descripción") }, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Muted(shortDate(r.date) + note)
}

/** The balances of the bank, or of `who` it is, against those of Keel, one for each statement. */
@Composable
fun Comparisons(list: List<Comparison>, currency: Currency, who: String = tr("el banco")) {
    if (list.isEmpty()) return
    val wrong = list.filter { it.bank != it.keel }
    val n = list.size
    Column(Modifier.padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(4.dp)) {
        if (wrong.isEmpty()) return@Column Text(if (n == 1) tr("El saldo al {date} coincide con {who}.", "date" to shortDate(list[0].to), "who" to who) else tr("Los {n} saldos coinciden con {who}.", "n" to n, "who" to who), color = palette.inflow, fontWeight = Strong)
        Problem(if (n == 1) tr("El saldo no coincide con {who}.", "who" to who) else tr("Saldos que no coinciden con {who}: {count} de {total}.", "who" to who, "count" to wrong.size, "total" to n))
        wrong.take(12).forEach { Muted(tr("{date}: {who} dice {amount} y Keel, {amount2}.", "date" to shortDate(it.to), "who" to who, "amount" to said(it.bank, currency), "amount2" to said(it.keel, currency))) }
    }
}

class ImportedAccount(
    val name: String, val place: Place, val currency: Currency, val comparisons: List<Comparison>, val who: String = tr("el banco"), /** What else it was compared with. */ val more: @Composable () -> Unit = {},
)

@Composable
fun ImportResult(created: Int, accounts: List<ImportedAccount>, hasNext: Boolean, onDone: () -> Unit) {
    val navigator = LocalNavigator.current
    // Whoever leaves without touching the button has also finished: it is not to be reviewed again.
    val finish by rememberUpdatedState(onDone)
    DisposableEffect(Unit) { onDispose { finish() } }
    ReviewPage({ Action(if (hasNext) tr("Seguir con el próximo archivo") else tr("Terminar"), Modifier.fillMaxWidth().testTag("finish-import"), Look.Strong, onClick = onDone) }) {
        item("result") {
            Column(Modifier.padding(Edge), Arrangement.spacedBy(12.dp)) {
                Badge(Icons.Check, palette.inflow)
                Title(if (created == 0) tr("No había movimientos nuevos") else tr("Entraron {count}", "count" to pluralize(created, "movimiento")), Modifier.testTag("import-result"))
            }
        }
        items(accounts) { a ->
            Column {
                Action(a.name, Modifier.padding(start = 10.dp), Look.Quiet) { navigator.open(a.place) }
                Comparisons(a.comparisons, a.currency, a.who)
                a.more()
            }
        }
    }
}
