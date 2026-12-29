package io.creies.keel.cards.ui

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.cards.domain.CardSummary
import io.creies.keel.cards.domain.missingText
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.effects.rolling
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.relativeDay
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.installments.domain.inInstallments
import io.creies.keel.installments.ui.PurchaseRow
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.schedules.domain.changeOf
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.TransactionKind

@Composable
fun CardScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val cards by session.agenda.cards.collectAsState()
    val views by session.agenda.views.collectAsState()
    val card = cards?.find { it.accountId == id }
    val view = views[id]
    fun configure() = navigator.open(Place.Configure(id, SystemClock.elapsedRealtime()))
    Header(card?.name.orEmpty(), onBack = navigator::back) {
        if (view?.settings != null) Action(tr("Configurar"), Modifier.testTag("configure"), Look.Quiet) { configure() }
    }
    if (card == null) return if (cards == null) Loading() else Empty(tr("Esa tarjeta no existe."))
    val status = card.status
    if (status == null) {
        Column(Modifier.padding(horizontal = Edge, vertical = 12.dp), Arrangement.spacedBy(16.dp)) {
            Text(tr("Debes {amount}. Escribe el cupo, el corte y el pago para calcular cada mínimo, o importa un extracto de la tarjeta.", "amount" to said(card.debt, card.currency)))
            Buttons {
                Action(tr("Configurar tarjeta"), Modifier.testTag("configure"), Look.Strong) { configure() }
                Action(tr("Movimientos")) { navigator.open(Place.Movements(Filter(account = id))) }
                Manage(card)
            }
        }
        return
    }
    val detail = view?.detail
    var all by rememberSaveable { mutableStateOf(false) }
    Page(Modifier.fillMaxSize().testTag("card-page"), 32.dp) {
        item("limit") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(8.dp)) {
                Muted(if (status.last4.isEmpty()) tr("Cupo disponible") else tr("Cupo disponible, termina en {number}", "number" to status.last4))
                BigFigure(status.available, card.currency)
                LimitBar(listOf(card))
                LimitFoot(status.limit, status.available, card.currency)
                missingText(status.missingRates)?.let {
                    Muted(it)
                    Action(tr("Agregar la tasa"), onClick = ::configure)
                }
            }
        }
        item("pay") { Pay(card, Modifier.padding(top = 20.dp)) }
        if (detail == null) {
            item("loading") { Loading() }
            return@Page
        }
        val (long, single) = detail.purchases.partition { it.inInstallments }
        if (long.isNotEmpty()) {
            item("installments") { Title(tr("Compras a cuotas"), Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 12.dp)) }
            items(long, { it.transactionId }) { PurchaseRow(it, card.currency, Modifier.animateItem()) }
        }
        item("cutoffs") { Cutoffs(id, detail, card.currency, Modifier.padding(top = 28.dp)) }
        if (card.debt > 0) item("simulator") { Simulator(id, card.currency, detail, status.minimumPending, card.debt, Modifier.padding(top = 28.dp)) }
        item("purchases") {
            Column(Modifier.padding(start = Edge, end = Edge, top = 28.dp, bottom = 6.dp), Arrangement.spacedBy(4.dp)) {
                Title(if (long.isEmpty()) tr("Compras por pagar") else tr("Compras a 1 cuota por pagar"))
                if (single.isEmpty()) Muted(if (long.isEmpty()) tr("No debes ninguna compra.") else tr("No debes ninguna compra a 1 cuota."))
            }
        }
        items(if (all) single else single.take(SHOWN), { it.transactionId }) { Purchase(it, card.currency, Modifier.animateItem()) }
        if (single.size > SHOWN) {
            item("more") { Action(if (all) tr("Ver menos") else tr("Ver las {length} compras", "length" to single.size), Modifier.padding(start = 10.dp), Look.Quiet) { all = !all } }
        }
    }
}

private const val SHOWN = 8

/** What is due now, with the payments still to be sent already taken off: nobody pays twice. */
@Composable
private fun Pay(card: CardSummary, modifier: Modifier) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val queued by session.outbox.list.collectAsState()
    val waiting = remember(queued, card) { changeOf(card.accountId, queued, today()).paid }
    val s = card.status ?: return
    Sheet(modifier.testTag("pay"), 3) {
        if (s.minimumPending > 0) {
            val due = s.due
            val until = due?.let { if (s.overdue) tr("Venció el {date}, {when}", "date" to shortDate(it), "when" to relativeDay(it)) else tr("Hasta el {date}, {when}", "date" to shortDate(it), "when" to relativeDay(it)) }.orEmpty()
            Muted(tr("Falta pagar del mínimo"))
            Amount(rolling(s.minimumPending), card.currency, style = MaterialTheme.typography.headlineSmall)
            if (s.overdue) Problem(until) else Muted(until)
        } else {
            Text(tr("El mínimo está pagado."), color = palette.inflow, fontWeight = Strong)
            Muted(tr("Próximo corte: {date}, {when}", "date" to shortDate(s.nextCutoff), "when" to relativeDay(s.nextCutoff)))
        }
        if (waiting > 0) Muted(tr("Ya está descontado tu pago de {value}, que se envía cuando haya conexión.", "value" to said(waiting, card.currency)), Modifier.testTag("waiting-payment"))
        Buttons {
            if (card.debt > 0) {
                Action(tr("Registrar un pago"), Modifier.testTag("pay-card"), if (s.minimumPending > 0) Look.Strong else Look.Plain) {
                    val amount = s.minimumPending.takeIf { it > 0 } ?: card.debt
                    val form = Form(kind = TransactionKind.Transfer, amount = toInput(amount), target = card.accountId, description = tr("Pago {name}", "name" to card.name))
                    navigator.open(Place.Record(form, SystemClock.elapsedRealtime()))
                }
            }
            Action(tr("Movimientos")) { navigator.open(Place.Movements(Filter(account = card.accountId))) }
            Manage(card)
        }
    }
}

/** What any account can do. */
@Composable
private fun Manage(card: CardSummary) {
    val navigator = LocalNavigator.current
    Action(tr("Cuadrar"), look = Look.Quiet) { navigator.open(Place.Reconcile(card.accountId)) }
    Action(tr("Editar cuenta"), look = Look.Quiet) { navigator.open(Place.EditAccount(card.accountId, isNew = false, AccountKind.Card, now())) }
}

/** What each cutoff charged and what the next ones will. The one being read is chosen in the chart or with the arrows. */
