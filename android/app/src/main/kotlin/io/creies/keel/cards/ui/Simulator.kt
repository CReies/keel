package io.creies.keel.cards.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.cards.domain.CardProgress
import io.creies.keel.cards.domain.Simulation
import io.creies.keel.cards.domain.missingText
import io.creies.keel.core.design.charts.Gauge
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Chip
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.OnCard
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.card
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.session.LocalSession
import kotlinx.coroutines.delay

/** What paying an amount would do. Nothing is saved. */
@Composable
fun Simulator(id: String, currency: Currency, detail: CardProgress, minimum: Long, debt: Long, modifier: Modifier = Modifier) {
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val changes by session.sync.changes.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(today()) }
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<Simulation?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val amount = parseAmount(text)?.takeIf { it > 0 }
    LaunchedEffect(amount, date, target, changes, connection.online) {
        if (amount == null || !connection.online) return@LaunchedEffect
        // While it is typed.
        delay(300)
        try {
            result = session.client.cards.simulate(id, amount, date, target)
            error = null
        } catch (e: ApiError) {
            session.forgetIfClosed(e)
            error = e.message
        }
    }
    val around = if (finish.cards == Cards.Plain) modifier.padding(horizontal = Edge) else modifier.padding(horizontal = Edge).fillMaxWidth().card(1).padding(16.dp)
    Column(around, Arrangement.spacedBy(12.dp)) {
        OnCard(1) {
            Title("Simular un pago")
            if (!connection.online) return@OnCard Muted("Para simular necesitas conexión con Keel.")
            AmountEntry("Si pago", text, { text = it }, "simulate")
            Buttons {
                if (minimum > 0) Chip("El mínimo", amount == minimum) { text = toInput(minimum) }
                if (debt > minimum) Chip("Toda la deuda", amount == debt) { text = toInput(debt) }
            }
            DateEntry("El día", date, { date = it }, "simulate-date", help = "Entre hoy y el próximo corte, ${shortDate(detail.next.cutoff)}.")
            val deferred = detail.purchases.filter { it.installmentsLeft > 0 }
            if (deferred.isNotEmpty()) {
                Pick(
                    "Lo que sobre del mínimo abona a",
                    listOf(Option<String?>(null, "Lo que decida el banco")) + deferred.map { Option(it.transactionId, "${it.description.ifEmpty { "Compra" }}, ${shortDate(it.date)}") },
                    target, { target = it }, "simulate-target",
                )
            }
            Column(Modifier.fillMaxWidth().animateContentSize().testTag("simulation")) {
                val s = result
                if (amount != null) error?.let { Problem(it) } ?: s?.let { Result(it, currency) }
            }
        }
    }
}

@Composable
private fun Result(s: Simulation, currency: Currency) {
    val p = palette
    val saved = s.futureInterestWithMinimum - s.futureInterest
    val sooner = s.cutoffsLeftWithMinimum - s.cutoffsLeft
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (s.shortfall > 0) {
            Problem("Te faltan ${said(s.shortfall, currency)} para el mínimo. ${if (s.coversAlternative) "Alcanza el pago alternativo: no hay mora." else "Lo que falte queda en mora."}")
        } else Text(if (s.minimumPending > 0) "Cubre el mínimo." else "No había mínimo pendiente.", color = p.inflow, fontWeight = Strong)
        if (s.futureInterestWithMinimum > 0) {
            val most = maxOf(s.futureInterest, s.futureInterestWithMinimum).toFloat()
            Text("Intereses hasta terminar", fontWeight = Strong)
            Interest("Con este pago", s.futureInterest, most, p.chart(), currency)
            Interest("Solo con el mínimo", s.futureInterestWithMinimum, most, p.border, currency)
        }
        Line("Deuda después del pago", said(s.debtAfter, currency))
        if (s.prepaid > 0) Line("Abona a cuotas futuras", said(s.prepaid, currency))
        if (s.credit > 0) Line("Queda a favor", said(s.credit, currency))
        if (s.lateInterest > 0) Line("Mora en el próximo corte", said(s.lateInterest, currency))
        s.next?.let { Line("Mínimo del ${shortDate(it.cutoff)}", said(it.minimum, currency)) }
        val less = listOfNotNull(
            if (saved > 0) "ahorras ${said(saved, currency)} de intereses" else null,
            if (sooner > 0) "terminas ${pluralize(sooner, "corte")} antes" else null,
        )
        val end = if (s.cutoffsLeft > 0) "Terminas de pagar en ${pluralize(s.cutoffsLeft, "corte")}." else "No queda nada por cobrar."
        Muted(if (less.isEmpty()) end else "$end Frente a pagar solo el mínimo, ${less.joinToString(" y ")}.")
        missingText(s.missingRates)?.let { Muted(it) }
    }
}

@Composable
private fun Interest(name: String, cents: Long, most: Float, color: Color, currency: Currency) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Muted("$name: ${said(cents, currency)}")
        Gauge(cents / most, color, height = 10.dp)
    }
}

@Composable
private fun Line(name: String, value: String) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        Text(name, Modifier.weight(1f))
        Text(value)
    }
}
