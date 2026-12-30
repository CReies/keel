package io.creies.keel.investments.ui.prices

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
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.ofUnit
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.sorted
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.Portfolio
import io.creies.keel.investments.domain.rateName
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession

/** The rates of the currencies in use, and the published values. */
@Composable
internal fun Prices(p: Portfolio, model: PricesViewModel) {
    val navigator = LocalNavigator.current
    val accounts by LocalSession.current.accounts.collectAsState(null)
    val state by model.state.collectAsState()
    val foreign = sorted(accounts.orEmpty().filter { !it.archived && it.currency != mainCurrency() }.map { it.currency })
    val updates = foreign.isNotEmpty() || p.accounts.any { a -> a.assets.any { it.isFollowed } }
    if (foreign.isEmpty() && !updates) return
    Column(Modifier.padding(start = Edge, end = Edge, top = 28.dp), Arrangement.spacedBy(8.dp)) {
        Title(tr("Precios"))
        foreign.forEach { c ->
            val r = p.rates.find { it.currency == c }
            Text(r?.let { tr("{rateText}, del {date}.", "rateText" to rateName(it), "date" to shortDate(it.date)) } ?: tr("Falta la tasa {ofCurrency}.", "ofCurrency" to c.ofUnit))
            if (r?.stale == true) Muted(tr("La fuente no respondió la última vez."))
            Action(tr("Escribir la {ofCurrency}", "ofCurrency" to c.ofUnit), Modifier.testTag("write-rate")) { navigator.open(Place.WriteRate(c, now())) }
        }
        if (updates) Action(if (REFRESH in state.busy) tr("Actualizando…") else tr("Actualizar precios"), enabled = state.can(REFRESH), onClick = model::refresh)
        // The license of the official data asks to say whose it is.
        val isTrm = { c: Currency -> c == Currency.USD && mainCurrency() == Currency.COP }
        if (foreign.any(isTrm) || p.accounts.any { a -> a.assets.any { it.fundCode != null } }) Muted(tr("TRM y valores de fondos: Superintendencia Financiera de Colombia, en datos.gov.co, CC BY-SA 4.0."))
        if (foreign.any { !isTrm(it) }) Muted(tr("Otras tasas: bancos centrales, a través de Frankfurter."))
    }
}
