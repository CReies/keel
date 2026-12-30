package io.creies.keel.importing.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import io.creies.keel.importing.domain.NewIds
import io.creies.keel.importing.domain.OperationStatus
import io.creies.keel.importing.domain.PlatformDraft
import io.creies.keel.importing.domain.PlatformReading
import io.creies.keel.importing.domain.PlatformResult
import io.creies.keel.importing.domain.PlatformStatements
import io.creies.keel.importing.domain.RowStatus
import io.creies.keel.importing.domain.assetFor
import io.creies.keel.importing.domain.readingOf
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.rememberSaving
import io.creies.keel.session.screen.rememberAsked
import io.creies.keel.transactions.ui.rememberDescribe
import kotlinx.coroutines.delay

private val WHO = tr("la plataforma")
private const val FEW = 20

/** While the name is typed, nothing is asked. */
private const val PAUSE = 400L

private fun Set<Int>.toggled(i: Int) = if (i in this) this - i else this + i

/** The statements of a platform: whose they are, what enters and whether it adds up. */
@Composable
internal fun ReviewPlatform(p: PlatformStatements, left: LazyListScope.() -> Unit, hasNext: Boolean, onDone: () -> Unit) {
    val model = importModel()
    val session = LocalSession.current
    val accounts by session.accounts.collectAsState(null)
    val portfolio by session.investments.portfolio.collectAsState()
    rememberAsked { session.investments.refreshPortfolio() }
    val describe = rememberDescribe()
    val saving = rememberSaving()
    val open = rememberOpen()
    val ids = remember { NewIds(p) }
    var draft by remember { mutableStateOf(PlatformDraft(p.accountId, p.name)) }
    var name by remember { mutableStateOf(p.name) }
    LaunchedEffect(name) {
        if (name == draft.name) return@LaunchedEffect
        delay(PAUSE)
        draft = draft.copy(name = name)
    }
    val held = portfolio?.accounts?.find { it.id == draft.account }?.assets.orEmpty()
    val body: PlatformReading? = remember(draft, held) { if (draft.account == null && draft.name.isBlank()) null else p.readingOf(draft, held, ids) }
    val preview = rememberPreview(body) { body?.let { model.preview(it) } }
    var done by remember { mutableStateOf<PlatformResult?>(null) }
    done?.let { d ->
        val account = accounts?.find { it.id == d.accountId }?.name ?: draft.name
        return ImportResult(d.entering, listOf(ImportedAccount(account, Place.InvestmentPage(d.accountId), p.currency, d.comparisons, WHO) { UnitsCompared(d.units) }), hasNext, onDone)
    }
    val result = preview.value.takeIf { body != null }
    // A few new ones are seen without asking; many would hide the rest. The ones that cannot enter are always seen.
    var isOpened by remember { mutableStateOf(false) }
    LaunchedEffect(result) {
        if (result == null || isOpened) return@LaunchedEffect
        isOpened = true
        open.value = open.value + listOfNotNull(
            "operations ${OperationStatus.MissingUnits}", "operations ${OperationStatus.New}".takeIf { result.operations.count { it.status == OperationStatus.New } <= FEW },
            "cash ${RowStatus.New}".takeIf { result.cash.count { it.status == RowStatus.New } <= FEW },
        )
    }
    ReviewPage(
        footer = if (body == null) null else ({
            ImportFooter(result?.entering ?: 0, saving.busy || name != draft.name || preview.isStale && preview.error == null, error = saving.error ?: preview.error?.message) {
                var answer: PlatformResult? = null
                saving.save(preview.error == null, { done = answer }) { answer = model.confirm(body) }
            }
        }),
    ) {
        left()
        item("whose") { WhoseStatements(p, draft, name, accounts.orEmpty(), { name = it }) { draft = it } }
        if (held.isNotEmpty()) group("assets", tr("Tus inversiones"), p.assets, open) { x ->
            Pick(
                x.name, held.map { Option<String?>(it.id, it.name) } + Option(null, tr("Crearla")), p.assetFor(draft, held, x.code), { v -> draft = draft.copy(assets = draft.assets + (x.code to v)) },
                "asset-${x.code}", Modifier.padding(horizontal = Edge, vertical = 6.dp), help = if (x.code == x.name) null else tr("En la plataforma, {code}.", "code" to x.code),
            )
        }
        if (body != null && result == null && preview.error == null) item("reading") { Loading() }
        if (preview.error != null) item("retry") { Action(tr("Reintentar"), Modifier.padding(horizontal = Edge, vertical = 12.dp), onClick = preview.retry) }
        if (result == null) return@ReviewPage
        item("compared") {
            Column(Modifier.padding(vertical = 12.dp)) {
                Comparisons(result.comparisons, p.currency, WHO)
                UnitsCompared(result.units)
            }
        }
        OperationStatus.entries.forEach { status ->
            val own = result.operations.withIndex().filter { it.value.status == status }
            if (status == OperationStatus.MissingUnits && own.isNotEmpty()) item("missing") {
                Problem(tr("Vendes más de lo que Keel sabe que tenías. Importa también los extractos de antes, o registra esas compras."), Modifier.padding(horizontal = Edge, vertical = 6.dp))
            }
            group("operations $status", status.title, own, open) { (i, x) -> OperationLine(p, x) { draft = draft.copy(skipOperations = draft.skipOperations.toggled(i)) } }
        }
        RowStatus.entries.forEach { status ->
            group("cash $status", tr("Efectivo. {title}", "title" to status.title), result.cash.withIndex().filter { it.value.status == status }, open) { (i, f) ->
                RowLine(f.row, p.currency, matchText(f, describe)) {
                    when (status) {
                        RowStatus.New -> Action(tr("Omitir"), look = Look.Quiet) { draft = draft.copy(skipCash = draft.skipCash + i) }
                        RowStatus.Skipped -> Action(tr("Incluir"), look = Look.Quiet) { draft = draft.copy(skipCash = draft.skipCash - i) }
                        RowStatus.Matches, RowStatus.Transfer -> Action(tr("Es otro"), look = Look.Quiet) { draft = draft.copy(separateCash = draft.separateCash + i) }
                        RowStatus.AlreadyImported -> Unit
                    }
                }
            }
        }
    }
}

/** The investment account they belong to, or the name of a new one. */
@Composable
private fun WhoseStatements(p: PlatformStatements, draft: PlatformDraft, name: String, accounts: List<Account>, onName: (String) -> Unit, onChange: (PlatformDraft) -> Unit) {
    val options = accounts.filter { it.kind == AccountKind.Investment && it.currency == p.currency && !it.archived }
    Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(12.dp)) {
        Title(p.name)
        Pick(
            tr("Cuenta de inversión"), options.map { Option<String?>(it.id, it.name) } + Option(null, tr("Crear una cuenta")), draft.account, { onChange(draft.copy(account = it, assets = emptyMap())) }, "platform-account",
            help = tr("{count}, del {date} al {date2}.", "count" to pluralize(p.statements.size, "extracto"), "date" to shortDate(p.statements.first().from), "date2" to shortDate(p.statements.last().to)) + if (p.duplicates > 0) " " + tr("Repetidos: {count}.", "count" to p.duplicates) else "",
        )
        if (draft.account == null) TextEntry(tr("Nombre de la cuenta"), name, onName, "platform-name", error = tr("Escribe un nombre.").takeIf { name.isBlank() }, limit = 60)
        p.gaps.forEach { (a, b) -> Problem(tr("Falta un extracto entre el {date} y el {date2}.", "date" to shortDate(a), "date2" to shortDate(b))) }
    }
}
