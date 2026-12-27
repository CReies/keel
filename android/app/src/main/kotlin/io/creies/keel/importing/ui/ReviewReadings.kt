package io.creies.keel.importing.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.accounts.domain.NewAccount
import io.creies.keel.accounts.ui.pageOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.importing.domain.ImportPart
import io.creies.keel.importing.domain.ReadRow
import io.creies.keel.importing.domain.Reading
import io.creies.keel.importing.domain.ReadingResult
import io.creies.keel.importing.domain.Readings
import io.creies.keel.importing.domain.RowStatus
import io.creies.keel.importing.domain.openingFor
import io.creies.keel.importing.domain.readingFor
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberDoing
import io.creies.keel.session.rememberSaving
import io.creies.keel.transactions.domain.Line
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.ui.rememberDescribe
import kotlin.math.abs

private const val FEW = 20

/** Preview and confirmation of rows read from statements or a CSV, under what chooses where they go. */
@Composable
fun ReviewReadings(
    file: String, readings: List<Reading>, hasNext: Boolean, onDone: () -> Unit, blockedBy: String? = null, onImport: suspend () -> Unit = {}, header: LazyListScope.() -> Unit,
) {
    val session = LocalSession.current
    val accounts by session.accounts.collectAsState(null)
    val describe = rememberDescribe()
    val saving = rememberSaving()
    val open = rememberOpen()
    // What was decided about each row of each account, by its position.
    var skip by remember { mutableStateOf<Map<String, Set<Int>>>(emptyMap()) }
    var separate by remember { mutableStateOf<Map<String, Set<Int>>>(emptyMap()) }
    val body = remember(file, readings, skip, separate) {
        Readings(file, readings.map { it.copy(skip = skip[it.accountId].orEmpty().sorted(), separate = separate[it.accountId].orEmpty().sorted()) })
    }
    val preview = rememberPreview(body) { if (body.readings.isEmpty()) emptyList() else session.client.imports.previewReading(body) }
    var done by remember { mutableStateOf<List<ReadingResult>?>(null) }
    // A few new ones are seen without asking; many would hide the rest.
    var opened by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(preview.value) {
        val fresh = preview.value.orEmpty().filter { it.accountId !in opened }
        opened = opened + fresh.map { it.accountId }
        open.value = open.value + fresh.filter { r -> r.rows.count { it.status == RowStatus.New } <= FEW }.map { "${it.accountId} ${RowStatus.New}" }
    }
    fun news(list: List<ReadingResult>) = list.sumOf { r -> r.rows.count { it.status == RowStatus.New } }
    fun accountOf(id: String) = accounts?.find { it.id == id }
    fun currencyOf(id: String) = accountOf(id)?.currency ?: Currency.COP

    done?.let { list ->
        return ImportResult(news(list), list.map { r -> ImportedAccount(accountOf(r.accountId)?.name.orEmpty(), accountOf(r.accountId)?.let(::pageOf) ?: Place.AccountPage(r.accountId), currencyOf(r.accountId), r.comparisons) }, hasNext, onDone)
    }
    val results = preview.value.orEmpty().takeIf { readings.isNotEmpty() }.orEmpty()
    ReviewPage(
        footer = if (readings.isEmpty()) blockedBy?.let { { Muted(it) } } else ({
            ImportFooter(news(results), saving.busy || preview.isStale && preview.error == null, blockedBy, saving.error ?: preview.error?.message) {
                var answer = emptyList<ReadingResult>()
                saving.save(preview.error == null, { done = answer }) {
                    onImport()
                    answer = session.client.imports.confirmReading(body)
                }
            }
        }),
    ) {
        header()
        if (readings.isNotEmpty() && preview.value == null && preview.error == null) item("reading") { Loading() }
        if (preview.error != null) item("retry") { Action("Reintentar", Modifier.padding(start = Edge), onClick = preview.retry) }
        results.forEach { r ->
            val id = r.accountId
            item("account $id") {
                Column(Modifier.padding(top = 20.dp)) {
                    Title(accountOf(id)?.name.orEmpty(), Modifier.padding(horizontal = Edge))
                    Comparisons(r.comparisons, currencyOf(id))
                }
            }
            RowStatus.entries.forEach { status ->
                val own = r.rows.withIndex().filter { it.value.status == status }
                group("$id $status", status.title, own, open) { (i, f) ->
                    RowLine(f.row, currencyOf(id), matchText(f, describe)) {
                        when (status) {
                            RowStatus.New -> Action("Omitir", look = Look.Quiet) { skip = skip + (id to skip[id].orEmpty() + i) }
                            RowStatus.Skipped -> if (f.row.amount != 0L) Action("Incluir", look = Look.Quiet) { skip = skip + (id to skip[id].orEmpty() - i) }
                            RowStatus.Matches, RowStatus.Transfer -> Action("Es otro", look = Look.Quiet) { separate = separate + (id to separate[id].orEmpty() + i) }
                            RowStatus.AlreadyImported -> Unit
                        }
                    }
                }
            }
        }
    }
}

/** Which transaction of Keel the row joins. */
@Composable
private fun matchText(f: ReadRow, describe: (Transaction) -> Line): String {
    val m = f.transaction ?: return ""
    if (f.status != RowStatus.Matches && f.status != RowStatus.Transfer) return ""
    val v = describe(m)
    return listOfNotNull(
        ", con ${v.title}", ", ${v.account}".takeIf { f.status == RowStatus.Transfer }, " del ${shortDate(m.date)}".takeIf { m.date != f.row.date },
        if (f.status == RowStatus.Matches && abs(v.amount) != abs(f.row.amount)) " por ${said(v.amount, v.currency)}" else null,
    ).joinToString("")
}

@Composable
fun ReviewStatements(part: ImportPart.Statements, left: LazyListScope.() -> Unit, hasNext: Boolean, onDone: () -> Unit) {
    val session = LocalSession.current
    val accounts by session.accounts.collectAsState(null)
    val doing = rememberDoing()
    var targets by remember { mutableStateOf(part.products.associate { it.product to it.accountId }) }
    val chosen = targets.values.filterNotNull()
    val isRepeated = chosen.toSet().size < chosen.size
    val readings = remember(targets) { if (isRepeated) emptyList() else part.products.mapNotNull { p -> targets[p.product]?.let { readingFor(p, it) } } }
    val options = accounts.orEmpty().filter { it.kind != AccountKind.Loan }
    ReviewReadings(
        part.name, readings, hasNext, onDone,
        blockedBy = if (isRepeated) "Dos bancos apuntan a la misma cuenta. Elige una distinta para cada uno." else "Elige o crea la cuenta de cada banco para ver qué entra.".takeIf { readings.isEmpty() },
    ) {
        left()
        items(part.products, { it.product }) { p ->
            val account = targets[p.product]
            Column(Modifier.padding(start = Edge, end = Edge, bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
                Pick(
                    p.product.label, listOf(Option<String?>(null, "No importar")) + options.map { Option<String?>(it.id, it.name) }, account, { targets = targets + (p.product to it) }, "target-${p.product.name}",
                    help = "${pluralize(p.statements.size, "extracto")}, del ${shortDate(p.statements.first().from)} al ${shortDate(p.statements.last().to)}." +
                        if (p.duplicates == 0) "" else " ${pluralize(p.duplicates, "repetido")} no ${if (p.duplicates == 1) "se usa" else "se usan"}.",
                )
                if (account == null) Action("Crear la cuenta ${p.product.label}", Modifier.testTag("create-${p.product.name}"), enabled = !doing.busy) {
                    val (balance, date) = openingFor(p.statements.first())
                    doing.run {
                        val a = session.client.accounts.addAccount(NewAccount(newId(), p.product.label, p.product.kind, Currency.COP, chargesGmf = false, balance, date))
                        targets = targets + (p.product to a.id)
                        session.notices.say("Cuenta ${a.name} creada")
                    }
                }
                p.gaps.forEach { (a, b) -> Problem("Falta un extracto entre el ${shortDate(a)} y el ${shortDate(b)}.") }
            }
        }
    }
}
