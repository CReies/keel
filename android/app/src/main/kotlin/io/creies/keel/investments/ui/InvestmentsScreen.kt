package io.creies.keel.investments.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Title
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.WhenEnded
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.screenModel

@Composable
fun InvestmentsScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.investments.portfolio.collectAsState()
    val asked = rememberAsked { session.investments.refreshPortfolio() }
    val model = screenModel { PricesViewModel(tools, investments::refreshPrices, investments::refreshPortfolio) }
    WhenEnded(model.tasks)
    Header("Inversiones", onBack = navigator::back)
    val p = portfolio ?: return Unseen(asked)
    Page(Modifier.fillMaxSize().testTag("portfolio"), 32.dp) {
        if (p.accounts.isEmpty()) item("none") { Text("Agrega tus CDT, fondos y acciones para ver cuánto valen hoy y cuánto han ganado.", Modifier.padding(horizontal = Edge, vertical = 16.dp)) }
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
        p.accounts.forEach { a ->
            item(a.id) {
                Row(Modifier.fillMaxWidth().padding(start = Edge, end = 10.dp, top = 20.dp, bottom = 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Title(a.name, Modifier.weight(1f))
                    Action("Ver", Modifier.testTag("see-account"), Look.Quiet) { navigator.open(Place.InvestmentPage(a.id)) }
                }
            }
            item("holdings ${a.id}") { Holdings(a) }
        }
        item("prices") { Prices(p, model) }
    }
}
