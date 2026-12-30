package io.creies.keel.accounts.ui

import android.os.SystemClock
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.BuildConfig
import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.accounts.domain.Section
import io.creies.keel.accounts.domain.groupsOf
import io.creies.keel.accounts.domain.sectionOf
import io.creies.keel.bank.ui.NoticesLine
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.CardAction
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
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.effects.Corner
import io.creies.keel.core.design.effects.LocalHarbor
import io.creies.keel.core.design.effects.Taps
import io.creies.keel.core.design.effects.rememberStill
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.here
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import io.creies.keel.goals.ui.PlansBlock
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.panel.ui.MonthCard
import io.creies.keel.region.ui.RegionProposal
import io.creies.keel.schedules.ui.SoonBlock
import io.creies.keel.session.LocalSession
import io.creies.keel.session.server.mismatch
import kotlinx.coroutines.launch

/** Each kind opens the page that says more about it. */
fun pageOf(a: Account): Place = when (a.kind) {
    AccountKind.Card -> Place.CardPage(a.id)
    AccountKind.Loan -> Place.LoanPage(a.id)
    AccountKind.Investment -> Place.InvestmentPage(a.id)
    else -> Place.AccountPage(a.id)
}

@Composable
fun AccountsScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val all by session.accounts.collectAsState(null)
    val failure by session.sync.failure.collectAsState()
    val server by session.sync.server.collectAsState()
    val hidden = LocalHidden.current
    ReportDrawnWhen { all != null || failure != null }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val harbor = LocalHarbor.current
    val taps = remember { Taps(5) }
    val still = rememberStill()
    val moves by session.device.effects.collectAsState()
    Header("Keel", mark = Icons.Hull, onTitle = {
        scope.launch { list.animateScrollToItem(0) }
        if (taps.tap(SystemClock.elapsedRealtime())) {
            if (moves && !still) harbor.depart() else session.notices.say(tr("¡Buen viento y buena mar!"))
        }
    }) {
        IconAction(if (hidden) Icons.EyeOff else Icons.Eye, if (hidden) tr("Mostrar montos") else tr("Ocultar montos")) { session.device.hide(!hidden) }
        Action(tr("Ajustes"), look = Look.Quiet) { navigator.open(Place.Settings) }
    }
    val known = all
    if (known == null) {
        failure?.let { Empty(it.message.orEmpty(), action = tr("Reintentar")) { session.sync.start() } } ?: Loading()
        return
    }
    val groups = remember(known, here) { groupsOf(known.filter { !it.archived }) }
    val archived = remember(known) { known.filter { it.archived } }
    var showsArchived by rememberSaveable { mutableStateOf(false) }
    fun add() = navigator.open(Place.EditAccount(newId(), isNew = true, AccountKind.Bank, now()))
    Page(Modifier.fillMaxSize().testTag("account-list"), 24.dp, list) {
        mismatch(BuildConfig.KEEL_VERSION, server)?.let { item("version") { Muted(it, Modifier.padding(horizontal = Edge, vertical = 8.dp)) } }
        item("month") { MonthCard(Modifier.padding(top = 4.dp, bottom = 24.dp)) }
        item("notices") { NoticesLine(Modifier.padding(bottom = 24.dp)) }
        if (groups.isEmpty()) item { Empty(tr("Agrega tus bancos, billeteras y efectivo con el saldo que tienen hoy, o importa tus extractos."), action = tr("Agregar cuenta"), look = Look.Strong) { add() } }
        if (groups.isEmpty()) item("region") { RegionProposal() }
        groups.forEachIndexed { i, g ->
            val cards = sectionOf(g.accounts.first()) == Section.Cards
            item(g.title) {
                Row(Modifier.fillMaxWidth().padding(start = Edge, end = 10.dp, top = if (i == 0) 4.dp else 28.dp, bottom = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Title(g.title)
                    val loans = sectionOf(g.accounts.first()).let { it == Section.Lent || it == Section.Borrowed }
                    if (sectionOf(g.accounts.first()) == Section.Investments) Action(tr("Ver todo"), look = Look.Quiet) { navigator.open(Place.Investments) }
                    if (loans) Action(tr("Abonos"), look = Look.Quiet) { navigator.open(Place.Loans) }
                    // This screen has no leading figure.
                    if (i == 0 && sectionOf(g.accounts.first()) == Section.Accounts) Corner(Modifier.padding(end = 10.dp), 44.dp)
                    if (cards) Action(tr("Cupos y pagos"), Modifier.testTag("cards-link"), Look.Quiet) { navigator.open(Place.Cards) }
                }
            }
            items(g.accounts, { it.id }) { AccountRow(it, Modifier.animateItem()) { navigator.open(pageOf(it)) } }
            if (g.accounts.size > 1) {
                item("total ${g.title}") {
                    Column(Modifier.padding(horizontal = Edge)) { Rule(palette.ink, 2.dp) }
                    LineRow(end = { Amount(rolling(g.total), g.currency, style = androidx.compose.material3.MaterialTheme.typography.titleMedium) }) { Text(tr("Total"), fontWeight = Strong) }
                }
            }
            // Right after what there is to pay it with.
            if (i == 0) {
                item("soon") { SoonBlock(Modifier.padding(top = 28.dp)) }
                item("plans") { PlansBlock(Modifier.padding(top = 28.dp)) }
            }
        }
        if (groups.isNotEmpty()) item("add") { CardAction(tr("Agregar cuenta"), Pictures.Plus, 0, Modifier.padding(start = Edge, end = Edge, top = 20.dp).testTag("add-account")) { add() } }
        if (archived.isNotEmpty()) {
            item("archived") {
                Action(if (showsArchived) tr("Ocultar las archivadas ({count})", "count" to archived.size) else tr("Ver las archivadas ({count})", "count" to archived.size), Modifier.padding(start = 10.dp, top = 20.dp), Look.Quiet) { showsArchived = !showsArchived }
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
internal fun Reconciled(a: Account) {
    if (a.kind == AccountKind.Investment || a.kind == AccountKind.Loan) return
    when {
        a.closedUntil == null -> Muted(tr("Sin cuadrar"))
        a.closedChange == 0L -> Muted(tr("Cuadrada al {date}", "date" to shortDate(a.closedUntil)))
        else -> Problem(tr("Cambió después de cuadrarla al {date}", "date" to shortDate(a.closedUntil)))
    }
}
