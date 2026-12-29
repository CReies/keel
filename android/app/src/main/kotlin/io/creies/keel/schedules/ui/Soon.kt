package io.creies.keel.schedules.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.Section
import io.creies.keel.accounts.domain.sectionOf
import io.creies.keel.core.design.charts.dotColumn
import io.creies.keel.core.design.charts.mark
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Block
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.Solid
import io.creies.keel.core.design.effects.rememberDrawing
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.effects.solid
import io.creies.keel.core.design.theme.ChartKind
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.groove
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.schedules.OfferReminders
import io.creies.keel.schedules.data.SOON_DAYS
import io.creies.keel.schedules.domain.CalendarFlow
import io.creies.keel.schedules.domain.CalendarItem
import io.creies.keel.schedules.domain.CalendarStatus
import io.creies.keel.schedules.domain.soonItems
import io.creies.keel.session.LocalSession
import kotlin.math.abs

/** The rest is a tap away: the first screen is to look at in a moment. */
private const val SHOWN = 4

/** What has to be paid soon, with the cards, and what would really be left. */
@Composable
fun SoonBlock(modifier: Modifier = Modifier) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val calendar by session.agenda.soon.collectAsState()
    val list by session.agenda.schedules.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val c = calendar ?: return
    val schedules = list?.schedules.orEmpty()
    val items = remember(c) { soonItems(c) }
    val totals = c.totals.filter { it.toPay > 0 }
    Block(2, modifier.testTag("soon"), 8.dp) {
        Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(6.dp)) {
            Title(tr("Debo pagar pronto"))
            totals.forEach { Amount(rolling(it.toPay), it.currency, style = MaterialTheme.typography.headlineSmall) }
            Muted(if (totals.isEmpty()) tr("Nada por pagar en los próximos {SOON_DAYS} días.", "SOON_DAYS" to SOON_DAYS) else tr("En los próximos {SOON_DAYS} días.", "SOON_DAYS" to SOON_DAYS))
            if (totals.isNotEmpty()) DaysAhead(items.filter { it.flow == CalendarFlow.Pay && !it.onCard }, Modifier.padding(vertical = 4.dp))
            totals.forEach { t ->
                val own = accounts.orEmpty().filter { !it.archived && it.currency == t.currency && sectionOf(it) == Section.Accounts }
                if (own.isEmpty()) return@forEach
                val left = own.sumOf { it.value } - t.toPay
                if (left < 0) Problem(tr("Te faltarían {amount} en tus cuentas para pagarlo.", "amount" to said(abs(left), t.currency))) else Muted(tr("Después de pagar te quedan {amount} en tus cuentas.", "amount" to said(left, t.currency)))
            }
        }
        PriceNotices(schedules)
        Column { items.take(SHOWN).forEach { i -> AgendaRow(i, schedules.find { it.id == i.id }, showsDate = true) } }
        Column(Modifier.padding(horizontal = Edge)) {
            if (items.size > SHOWN) Muted(tr("Y {value} más en el calendario.", "value" to items.size - SHOWN))
            Buttons {
                Action(tr("Calendario"), Modifier.testTag("calendar")) { navigator.open(Place.Calendar) }
                if (items.isNotEmpty()) OfferReminders()
            }
        }
    }
}

/** A mark for each day from today, with what the total adds up: taller where more has to be paid. The rows below say it in words. */
@Composable
private fun DaysAhead(items: List<CalendarItem>, modifier: Modifier) {
    val p = palette
    val drawn = rememberDrawing("soon", lively = true)
    val now = today()
    // What is overdue weighs on today. Of several currencies, each counts against its own.
    val days = remember(items, now) {
        val most = items.groupBy { it.currency }.mapValues { (_, l) -> l.maxOf { it.amount }.coerceAtLeast(1) }
        List(SOON_DAYS + 1) { n ->
            val date = addDays(now, n.toLong())
            val here = items.filter { if (n == 0) it.date <= date else it.date == date }
            val height = here.sumOf { (it.amount.toDouble() / most.getValue(it.currency)) }.coerceAtMost(1.0).toFloat()
            val late = here.any { it.status == CalendarStatus.Due && it.date < now }
            if (here.isEmpty()) null else height to late
        }
    }
    val chart = finish.chart
    val track = groove
    Column(modifier) {
        Canvas(Modifier.solid(Solid.Drawing).fillMaxWidth().height(44.dp)) {
            val slot = size.width / days.size
            val width = slot * 0.6f
            val dot = 4.dp.toPx()
            days.forEachIndexed { i, day ->
                val x = slot * i + (slot - width) / 2
                val height = if (day == null) dot else dot + (size.height - dot) * (0.25f + 0.75f * day.first) * drawn()
                val color = if (day == null) track else if (day.second) p.alert else p.spend
                when {
                    chart.kind != ChartKind.Dots -> drawRoundRect(color, Offset(x, size.height - height), Size(width, height), CornerRadius(minOf(chart.corner.toPx(), width / 2, height / 2)))
                    day == null -> mark(Offset(x + width / 2, size.height - 3.dp.toPx()), 3.dp.toPx(), color)
                    else -> dotColumn(x + width / 2, size.height, size.height - height, 6.dp.toPx(), color)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.SpaceBetween) {
            Muted(tr("Hoy"))
            Muted(tr("En {SOON_DAYS} días", "SOON_DAYS" to SOON_DAYS))
        }
    }
}
