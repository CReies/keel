package io.creies.keel.accounts

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.BuildConfig
import io.creies.keel.api.Account
import io.creies.keel.api.AccountKind
import io.creies.keel.api.Filter
import io.creies.keel.bank.NoticesLine
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.effects.Corner
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.shortDate
import io.creies.keel.goals.ui.PlansBlock
import io.creies.keel.loans.domain.LoanDirection
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.panel.MonthCard
import io.creies.keel.schedules.SoonBlock
import io.creies.keel.session.LocalSession
import io.creies.keel.session.mismatch
import io.creies.keel.shared.iconOf
import io.creies.keel.transactions.Buttons
import io.creies.keel.transactions.TransactionList

enum class Section(val title: String) {
    Accounts(""), Investments("Inversiones"), Lent("Me deben"), Cards("Tarjetas"), Borrowed("Debo en préstamos")
}

fun sectionOf(a: Account): Section = when {
    a.loan == LoanDirection.Lent -> Section.Lent
    a.loan == LoanDirection.Borrowed -> Section.Borrowed
    a.kind == AccountKind.Card -> Section.Cards
    a.kind == AccountKind.Investment -> Section.Investments
    else -> Section.Accounts
}

data class Group(val title: String, val currency: Currency, val accounts: List<Account>) {
    val total get() = accounts.sumOf { it.value }
}

/** Pesos first and, within each currency, what is available, invested, lent and owed. */
fun groupsOf(accounts: List<Account>): List<Group> = Currency.entries.flatMap { currency ->
    Section.entries.mapNotNull { section ->
        val list = accounts.filter { it.currency == currency && sectionOf(it) == section }
        val title = when {
            section == Section.Accounts -> currency.label
            currency == Currency.COP -> section.title
            else -> "${section.title} en ${currency.label.lowercase()}"
        }
        if (list.isEmpty()) null else Group(title, currency, list)
    }
}

/** Each kind opens the page that says more about it. */
fun pageOf(a: Account): Place = when (a.kind) {
    AccountKind.Card -> Place.CardPage(a.id)
    AccountKind.Loan -> Place.LoanPage(a.id)
    AccountKind.Investment -> Place.InvestmentPage(a.id)
    else -> Place.AccountPage(a.id)
}

/** Those in use, pesos first. */
fun currenciesOf(accounts: List<Account>, chosen: Currency = Currency.COP): List<Currency> =
    Currency.entries.filter { c -> c == chosen || accounts.any { it.currency == c && !it.archived } }

@Composable
fun AccountsScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val all by session.accounts.collectAsState(null)
    val failure by session.sync.failure.collectAsState()
    val server by session.sync.server.collectAsState()
    val hidden = LocalHidden.current
    ReportDrawnWhen { all != null || failure != null }
    Header("Cuentas") {
        IconAction(if (hidden) Icons.EyeOff else Icons.Eye, if (hidden) "Mostrar montos" else "Ocultar montos") { session.device.hide(!hidden) }
        Action("Ajustes", look = Look.Quiet) { navigator.open(Place.Settings) }
    }
    val list = all
    if (list == null) {
        failure?.let { Empty(it.message.orEmpty(), action = "Reintentar") { session.sync.start() } } ?: Loading()
        return
    }
    val groups = remember(list) { groupsOf(list.filter { !it.archived }) }
    val archived = remember(list) { list.filter { it.archived } }
    var showsArchived by rememberSaveable { mutableStateOf(false) }
    fun add() = navigator.open(Place.EditAccount(newId(), isNew = true, AccountKind.Bank, now()))
    Page(Modifier.fillMaxSize().testTag("account-list"), 24.dp) {
        mismatch(BuildConfig.KEEL_VERSION, server)?.let { item("version") { Muted(it, Modifier.padding(horizontal = Edge, vertical = 8.dp)) } }
        item("month") { MonthCard(Modifier.padding(top = 4.dp, bottom = 24.dp)) }
        item("notices") { NoticesLine(Modifier.padding(bottom = 24.dp)) }
        if (groups.isEmpty()) item { Empty("Agrega tus bancos, billeteras y efectivo con el saldo que tienen hoy, o importa tus extractos.", action = "Agregar cuenta", look = Look.Strong) { add() } }
        groups.forEachIndexed { i, g ->
            val cards = sectionOf(g.accounts.first()) == Section.Cards
            item(g.title) {
                Row(Modifier.fillMaxWidth().padding(start = Edge, end = 10.dp, top = if (i == 0) 4.dp else 28.dp, bottom = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Title(g.title)
                    val loans = sectionOf(g.accounts.first()).let { it == Section.Lent || it == Section.Borrowed }
                    if (sectionOf(g.accounts.first()) == Section.Investments) Action("Ver todo", look = Look.Quiet) { navigator.open(Place.Investments) }
                    if (loans) Action("Abonos", look = Look.Quiet) { navigator.open(Place.Loans) }
                    // This screen has no leading figure.
                    if (i == 0 && sectionOf(g.accounts.first()) == Section.Accounts) Corner(Modifier.padding(end = 10.dp), 44.dp)
                    if (cards) Action("Cupos y pagos", Modifier.testTag("cards-link"), Look.Quiet) { navigator.open(Place.Cards) }
                }
            }
            items(g.accounts, { it.id }) { AccountRow(it, Modifier.animateItem()) { navigator.open(pageOf(it)) } }
            if (g.accounts.size > 1) {
                item("total ${g.title}") {
                    Column(Modifier.padding(horizontal = Edge)) { Rule(palette.ink, 2.dp) }
                    LineRow(end = { Amount(rolling(g.total), g.currency, style = androidx.compose.material3.MaterialTheme.typography.titleMedium) }) { Text("Total", fontWeight = Strong) }
                }
            }
            // Right after what there is to pay it with.
            if (i == 0) {
                item("soon") { SoonBlock(Modifier.padding(top = 28.dp)) }
                item("plans") { PlansBlock(Modifier.padding(top = 28.dp)) }
            }
        }
        if (groups.isNotEmpty()) item("add") { Action("Agregar cuenta", Modifier.padding(start = Edge, top = 20.dp).testTag("add-account")) { add() } }
        if (archived.isNotEmpty()) {
            item("archived") {
                Action("${if (showsArchived) "Ocultar" else "Ver"} las archivadas (${archived.size})", Modifier.padding(start = 10.dp, top = 20.dp), Look.Quiet) { showsArchived = !showsArchived }
            }
            if (showsArchived) items(archived, { it.id }) { AccountRow(it) { navigator.open(pageOf(it)) } }
        }
    }
}

@Composable
private fun AccountRow(a: Account, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(onClick = onClick, icon = { Badge(iconOf(a.kind), palette.accent) }, end = { Amount(rolling(a.value), a.currency) }) {
            Text(a.name)
            Reconciled(a)
        }
    }
}

@Composable
private fun Reconciled(a: Account) {
    if (a.kind == AccountKind.Investment || a.kind == AccountKind.Loan) return
    when {
        a.closedUntil == null -> Muted("Sin cuadrar")
        a.closedChange == 0L -> Muted("Cuadrada al ${shortDate(a.closedUntil)}")
        else -> Problem("Cambió después de cuadrarla al ${shortDate(a.closedUntil)}")
    }
}

@Composable
fun AccountScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val accounts by session.accounts.collectAsState(null)
    val account = accounts?.find { it.id == id }
    Header(account?.name.orEmpty(), onBack = navigator::back)
    if (account == null) return if (accounts == null) Loading() else Empty("Esa cuenta no existe.")
    TransactionList(Filter(account = id)) {
        Column(Modifier.padding(horizontal = Edge)) {
            BigFigure(account.value, account.currency)
            Reconciled(account)
            Buttons {
                Action("Cuadrar", Modifier.testTag("reconcile-link")) { navigator.open(Place.Reconcile(id)) }
                if (account.kind != AccountKind.Loan) Action("Editar", Modifier.testTag("edit-account"), Look.Quiet) { navigator.open(Place.EditAccount(id, isNew = false, account.kind, now())) }
            }
        }
    }
}
