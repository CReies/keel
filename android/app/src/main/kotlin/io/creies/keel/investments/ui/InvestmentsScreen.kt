package io.creies.keel.investments.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Block
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.theme.turnOf
import io.creies.keel.core.language.tr
import io.creies.keel.investments.ui.prices.Prices
import io.creies.keel.investments.ui.prices.PricesViewModel
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.WhenEnded
import io.creies.keel.session.screen.rememberAsked
import io.creies.keel.session.screen.screenModel

@Composable
fun InvestmentsScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.investments.portfolio.collectAsState()
    val asked = rememberAsked { session.investments.refreshPortfolio() }
    val model = screenModel { PricesViewModel(tools, investments::refreshPrices, investments::refreshPortfolio) }
    WhenEnded(model.tasks)
    Header(tr("Inversiones"), onBack = navigator::back)
    val p = portfolio ?: return Unseen(asked)
    Page(Modifier.fillMaxSize().testTag("portfolio"), 32.dp) {
        if (p.accounts.isEmpty()) item("none") { Text(tr("Agrega tus CDT, fondos y acciones para ver cuánto valen hoy y cuánto han ganado."), Modifier.padding(horizontal = Edge, vertical = 16.dp)) }
        p.totals.forEach { t ->
            item("total ${t.currency}") {
                Column(Modifier.padding(start = Edge, end = Edge, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
                    BigFigure(t.value, t.currency, first = t == p.totals.first())
                    Gain(t.gain, t.value, t.currency)
                    Spread(p.accounts.filter { it.currency == t.currency })
                }
            }
        }
        item("add") { AddActions(null, isFirst = p.accounts.isEmpty()) }
        p.accounts.forEachIndexed { i, a ->
            item(a.id) {
                Block(turnOf(i), Modifier.padding(top = 16.dp)) {
                    LineRow(Modifier.testTag("platform"), onClick = { navigator.open(Place.InvestmentPage(a.id)) }, end = { Amount(a.value, a.currency) }) { Title(a.name) }
                    Holdings(a)
                }
            }
        }
        item("prices") { Prices(p, model) }
    }
}
