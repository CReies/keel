package io.creies.keel.investments.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.cards.ui.Fact
import io.creies.keel.core.design.charts.Key
import io.creies.keel.core.design.charts.Portions
import io.creies.keel.core.design.charts.Tone
import io.creies.keel.core.design.charts.toneOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Fold
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.percentOf
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.CdtStatus
import io.creies.keel.investments.domain.InvestmentAccount
import io.creies.keel.investments.domain.endText
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.panel.domain.percentText
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun AddActions(account: String?, isFirst: Boolean = false) {
    val navigator = LocalNavigator.current
    Column(Modifier.padding(horizontal = Edge)) {
        Buttons {
            Action(tr("Buscar fondo"), Modifier.testTag("add-fund"), if (isFirst) Look.Strong else Look.Plain) { navigator.open(Place.EditAsset(newId(), isNew = true, account, now())) }
            Action(tr("Agregar acción"), Modifier.testTag("add-stock")) { navigator.open(Place.EditAsset(newId(), isNew = true, account, now(), AssetKind.Stock)) }
            Action(tr("Agregar CDT"), Modifier.testTag("add-cdt")) { navigator.open(Place.EditCdt(newId(), null, account, now())) }
        }
    }
}

@Composable
internal fun Gain(gain: Long, value: Long, currency: Currency) {
    if (gain == 0L) return
    val percent = percentOf(abs(gain), value - gain)
    val amount = said(abs(gain), currency)
    Text(
        when {
            percent.isEmpty() -> if (gain > 0) tr("Has ganado {amount}.", "amount" to amount) else tr("Has perdido {amount}.", "amount" to amount)
            gain > 0 -> tr("Has ganado {amount}, {percent} de lo invertido.", "amount" to amount, "percent" to percent)
            else -> tr("Has perdido {amount}, {percent} de lo invertido.", "amount" to amount, "percent" to percent)
        },
        color = if (gain > 0) palette.inflow else palette.alert,
    )
}

/** In what the money is, from what weighs the most to what weighs the least. */
@Composable
internal fun Spread(accounts: List<InvestmentAccount>) {
    val p = palette
    val held = accounts.flatMap { a -> a.cdts.filter { it.status != CdtStatus.Closed }.map { it.name to it.value } + a.assets.filter { it.isHeld }.map { it.name to it.value } }.filter { it.second > 0 }.sortedByDescending { it.second }
    val cash = accounts.sumOf { it.cash }.coerceAtLeast(0)
    val whole = held.sumOf { it.second } + cash
    if (held.size + (if (cash > 0) 1 else 0) < 2) return
    // The small ones together: there are as many as colors tell apart.
    val shown = held.take(p.hues.size - 1)
    val rest = held.drop(shown.size).sumOf { it.second }
    val parts = shown.mapIndexed { i, (name, cents) -> Triple(name, cents, p.toneOf(i)) } +
        listOfNotNull(Triple(tr("Lo demás"), rest, p.toneOf(p.hues.lastIndex)).takeIf { rest > 0 }, Triple(tr("Efectivo"), cash, Tone(p.border)).takeIf { cash > 0 })
    Portions(parts.map { it.second to it.third }, whole)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.forEach { (name, cents, tone) -> Key("$name ${percentText((cents * 100.0 / whole).roundToInt())}", tone.color, dot = tone.dot) }
    }
}

@Composable
internal fun Holdings(a: InvestmentAccount) {
    val navigator = LocalNavigator.current
    var showsClosed by rememberSaveable(a.id) { mutableStateOf(false) }
    val (closed, open) = a.cdts.partition { it.status == CdtStatus.Closed }
    val (held, sold) = a.assets.partition { it.isHeld || it.gain == 0L }
    Column {
        open.forEach { c ->
            Holding(
                c.name, listOf(tr("CDT al {rate}\u00a0%.", "rate" to localDecimals(c.terms.annual)) + " " + c.endText()),
                Pictures.Bank, if (c.pending.isNotEmpty()) tr("Tiene intereses por registrar") else null, { Amount(c.value, a.currency) },
            ) { navigator.open(Place.CdtPage(c.id)) }
        }
        held.forEach { x ->
            val notes = if (!x.isHeld) listOf(tr("Sin unidades todavía")) else listOfNotNull(said(abs(x.gain), a.currency).let { if (x.gain < 0) tr("Pierde {amount}", "amount" to it) else tr("Gana {amount}", "amount" to it) }, x.price?.let { tr("Precio del {date}", "date" to shortDate(it.date)) }, tr("La fuente no respondió la última vez").takeIf { x.stale })
            Holding(x.name, notes, Pictures.Growth, null, { Amount(x.value, a.currency) }) { navigator.open(Place.AssetPage(x.id)) }
        }
        Fact(tr("Efectivo sin invertir"), a.currency, a.cash)
        if (a.value == 0L && a.cash == 0L && a.cdts.isEmpty() && a.assets.isEmpty()) Muted(tr("Todavía no has agregado lo que tienes aquí."), Modifier.padding(horizontal = Edge))
        if (a.cash < 0) Muted(tr("Está en negativo: falta registrar una transferencia hacia esta cuenta, o corregir el efectivo."), Modifier.padding(horizontal = Edge))
        if (closed.size + sold.size > 0) {
            Fold(tr("Ver las terminadas ({count})", "count" to closed.size + sold.size), tr("Ocultar las terminadas ({count})", "count" to closed.size + sold.size), showsClosed) { showsClosed = it }
            if (showsClosed) {
                closed.forEach { c -> Holding(c.name, listOfNotNull(c.closing?.let { tr("Terminó el {date}", "date" to shortDate(it.date)) }), Icons.Check, null, { Amount(c.earned.net, a.currency, signed = true) }) { navigator.open(Place.CdtPage(c.id)) } }
                sold.forEach { x -> Holding(x.name, listOf(tr("Sin unidades")), Icons.Check, null, { Amount(x.gain, a.currency, signed = true) }) { navigator.open(Place.AssetPage(x.id)) } }
            }
        }
    }
}

@Composable
private fun Holding(name: String, notes: List<String>, icon: ImageVector, warning: String?, end: @Composable () -> Unit, onClick: () -> Unit) = Column(Modifier.testTag("holding")) {
    Column(Modifier.padding(horizontal = Edge)) { Rule() }
    LineRow(onClick = onClick, icon = { Badge(icon, if (icon == Icons.Check) palette.muted else palette.inflow) }, end = end) {
        Text(name)
        notes.forEach { Muted(it) }
        if (warning != null) Problem(warning)
    }
}
