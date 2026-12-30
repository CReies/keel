package io.creies.keel.investments.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.rememberAsked

@Composable
fun InvestmentScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.investments.portfolio.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val asked = rememberAsked { session.investments.refreshPortfolio() }
    val a = portfolio?.accounts?.find { it.id == id }
    val account = accounts?.find { it.id == id }
    Header(a?.name ?: account?.name.orEmpty(), onBack = navigator::back) {
        Action(tr("Movimientos"), look = Look.Quiet) { navigator.open(Place.AccountPage(id)) }
    }
    if (account != null && (account.archived || account.kind != AccountKind.Investment)) return Empty(tr("Esta cuenta no tiene inversiones activas."))
    // One that was just created takes a moment to be in the portfolio.
    if (a == null) return Unseen(asked)
    Page(Modifier.fillMaxSize().testTag("investment-page"), 32.dp) {
        item("head") {
            Column(Modifier.padding(start = Edge, end = Edge, bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
                BigFigure(a.value, a.currency)
                Gain(a.gain, a.value, a.currency)
                Spread(listOf(a))
            }
        }
        item("holdings") { Holdings(a) }
        item("cash") { Action(tr("Corregir el efectivo"), Modifier.padding(start = 10.dp, top = 4.dp).testTag("correct-cash"), Look.Quiet) { navigator.open(Place.CorrectCash(a.id, now())) } }
        item("add") { AddActions(a.id) }
    }
}
