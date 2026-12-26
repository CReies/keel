package io.creies.keel.investments.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.shortDate
import io.creies.keel.investments.domain.Portfolio
import io.creies.keel.investments.domain.rateName
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberDoing

/** The rates of the currencies in use, and the published values. */
@Composable
internal fun Prices(p: Portfolio) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    val foreign = listOf(Currency.USD, Currency.EUR).filter { c -> accounts.orEmpty().any { it.currency == c && !it.archived } }
    val updates = Currency.USD in foreign || p.accounts.any { a -> a.assets.any { it.fundCode != null } }
    if (foreign.isEmpty() && !updates) return
    Column(Modifier.padding(start = Edge, end = Edge, top = 28.dp), Arrangement.spacedBy(8.dp)) {
        Title("Precios")
        foreign.forEach { c ->
            val r = p.rates.find { it.currency == c }
            val name = if (c == Currency.USD) "del dólar" else "del euro"
            Text(r?.let { "${rateName(it)}, del ${shortDate(it.date)}." } ?: "Falta la tasa $name.")
            if (r?.stale == true) Muted("La fuente no respondió la última vez.")
            Action("Escribir la $name", Modifier.testTag("write-rate")) { navigator.open(Place.WriteRate(c, now())) }
        }
        if (updates) Action(if (doing.busy) "Actualizando…" else "Actualizar precios", enabled = !doing.busy && connection.online) {
            doing.run {
                val all = session.client.investments.refreshPrices()
                session.investments.refreshPortfolio()
                session.notices.say(if (all) "Precios al día" else "Una fuente no respondió. Se conservan los últimos precios.")
            }
        }
    }
}
