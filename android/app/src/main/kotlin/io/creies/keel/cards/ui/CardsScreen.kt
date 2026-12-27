package io.creies.keel.cards.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.Section
import io.creies.keel.accounts.domain.sectionOf
import io.creies.keel.cards.domain.CardSummary
import io.creies.keel.cards.domain.LOW
import io.creies.keel.cards.domain.Totals
import io.creies.keel.cards.domain.percentLeft
import io.creies.keel.cards.domain.totalsOf
import io.creies.keel.core.design.charts.dots
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.EaseOut
import io.creies.keel.core.design.effects.Solid
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.effects.solid
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.groove
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.design.theme.turnOf
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.relativeDay
import io.creies.keel.core.format.shortDate
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession

/** One segment per card, as wide as its limit. The colored part is what is left. */
@Composable
fun LimitBar(cards: List<CardSummary>, modifier: Modifier = Modifier, thin: Boolean = false) {
    val known = cards.mapNotNull { it.status }.filter { it.limit > 0 }
    if (known.isEmpty()) return
    val p = palette
    val hidden = LocalHidden.current
    val drawn = rememberDrawing("limit")
    val track = groove
    val inDots = finish.chart.kind == ChartKind.Dots
    Row(modifier.solid(Solid.Drawing).fillMaxWidth().height(if (thin) 8.dp else 14.dp), Arrangement.spacedBy(3.dp)) {
        known.forEach { s ->
            val percent = percentLeft(s.available, s.limit)
            val left by animateFloatAsState(if (hidden) 0f else percent / 100f, tween(finish.time(650), easing = EaseOut), label = "left")
            val color = if (percent < LOW) p.alert else p.chart()
            if (inDots) Canvas(Modifier.weight(s.limit.toFloat()).fillMaxHeight()) { dots(1 - (1 - left) * drawn(), color, track) }
            else Canvas(Modifier.weight(s.limit.toFloat()).fillMaxHeight().clip(CircleShape)) {
                drawRect(track)
                // It starts whole and shortens to what is left.
                drawRect(color, size = Size(size.width * (1 - (1 - left) * drawn()), size.height))
            }
        }
    }
}

@Composable
fun LimitFoot(limit: Long, available: Long, currency: Currency) {
    val left = percentLeft(available, limit)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Muted("Cupo ${said(limit, currency)}")
        if (limit > 0 && left < LOW) Problem("Queda el $left\u00a0%") else Muted("Usado ${said(limit - available, currency)}")
    }
}

@Composable
fun CardsScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val cards by session.agenda.cards.collectAsState()
    val failure by session.sync.failure.collectAsState()
    Header("Tarjetas", onBack = navigator::back) {
        Action("Ver cuotas", Modifier.testTag("installments"), Look.Quiet) { navigator.open(Place.Installments) }
    }
    val list = cards ?: return failure?.let { Empty(it.message.orEmpty(), action = "Reintentar") { session.sync.start() } } ?: Loading()
    if (list.isEmpty()) return Empty("Agrega una cuenta de tipo tarjeta de crédito, o importa sus extractos desde Ajustes.")
    Page(Modifier.fillMaxSize().testTag("cards"), 24.dp) {
        val totals = totalsOf(list)
        totals.forEach { t ->
            if (t.ready.isNotEmpty()) item("total ${t.currency}") { Total(t, t == totals.first { it.ready.isNotEmpty() }, Modifier.padding(bottom = 20.dp)) }
            itemsIndexed(t.ready + t.pending, { _, it -> it.accountId }) { i, it -> CardRow(it, turnOf(i), Modifier.padding(bottom = 12.dp).animateItem()) }
        }
    }
}

@Composable
private fun Total(t: Totals, first: Boolean, modifier: Modifier) {
    val n = t.ready.size
    Column(modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
        Muted("Cupo disponible en ${if (n == 1) "tu tarjeta" else "tus $n tarjetas"}")
        BigFigure(t.available, t.currency, first = first)
        LimitBar(t.ready)
        LimitFoot(t.limit, t.available, t.currency)
        ToPay(t)
    }
}

/** Whether what is in the accounts covers the minimums. */
@Composable
private fun ToPay(t: Totals) {
    if (t.minimum == 0L) return Text("No tienes pagos mínimos pendientes.")
    val accounts by LocalSession.current.accounts.collectAsState(null)
    if (t.overdue) Problem("Hay un pago vencido.")
    val until = t.due?.let { if (t.ready.count { c -> c.status?.due != null } > 1) "; el primer pago vence el ${shortDate(it)}" else " hasta el ${shortDate(it)}" }.orEmpty()
    Text("De lo usado, debes pagar ${said(t.minimum, t.currency)}$until.")
    val have = accounts?.filter { !it.archived && it.currency == t.currency && sectionOf(it) == Section.Accounts }?.sumOf { it.balance } ?: return
    if (have >= t.minimum) Muted("Tienes ${said(have, t.currency)} en cuentas, te alcanza.") else Problem("Tienes ${said(have, t.currency)} en cuentas, no te alcanza.")
}

@Composable
private fun CardRow(c: CardSummary, soft: Int, modifier: Modifier) {
    val navigator = LocalNavigator.current
    val s = c.status
    Sheet(modifier.testTag("card"), soft, onClick = { navigator.open(Place.CardPage(c.accountId)) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Badge(Pictures.Card, palette.accent)
            Column(Modifier.weight(1f)) {
                Text(c.name, fontWeight = Strong)
                if (!s?.last4.isNullOrEmpty()) Muted("Termina en ${s.last4}")
            }
            Icon(Pictures.Next, null, Modifier.size(20.dp), palette.muted)
        }
        if (s == null) {
            Muted("Debes ${said(c.debt, c.currency)}. Falta configurar el cupo y el corte.")
            return@Sheet
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
            Muted("Disponible")
            Amount(rolling(s.available), c.currency, style = MaterialTheme.typography.titleLarge)
        }
        LimitBar(listOf(c), thin = true)
        LimitFoot(s.limit, s.available, c.currency)
        if (s.minimumPending > 0) {
            val due = s.due
            val text = "${if (s.overdue) "Pago vencido" else "Pago mínimo"}${due?.let { " ${if (s.overdue) "del" else "hasta el"} ${shortDate(it)}, ${relativeDay(it)}" }.orEmpty()}"
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { if (s.overdue) Problem(text) else Muted(text) }
                Amount(s.minimumPending, c.currency, style = MaterialTheme.typography.titleMedium)
            }
        } else Muted("Nada por pagar. Próximo corte: ${shortDate(s.nextCutoff)}")
    }
}
