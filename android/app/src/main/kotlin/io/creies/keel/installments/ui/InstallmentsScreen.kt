package io.creies.keel.installments.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.cards.domain.CardSummary
import io.creies.keel.cards.domain.PendingPurchase
import io.creies.keel.cards.domain.rateText
import io.creies.keel.core.design.charts.Gauge
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import io.creies.keel.installments.domain.currentViews
import io.creies.keel.installments.domain.installmentsOf
import io.creies.keel.loans.domain.progress
import io.creies.keel.loans.ui.LoanTerm
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession

@Composable
fun InstallmentsScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val cards by session.agenda.cards.collectAsState()
    val views by session.agenda.views.collectAsState()
    val loans by session.loans.all.collectAsState()
    val failure by session.sync.failure.collectAsState()
    val connection by session.connection.state.collectAsState()
    Header(tr("Cuotas"), onBack = navigator::back)
    val groups = remember(cards, views, loans) {
        val current = currentViews(cards ?: return@remember null, views) ?: return@remember null
        installmentsOf(current, loans ?: return@remember null)
    }
    if (groups == null) return when {
        !connection.online -> Empty(tr("Falta descargar los préstamos o el detalle de las tarjetas. Se verá cuando haya conexión."))
        failure != null -> Empty(failure?.message.orEmpty(), action = tr("Reintentar")) { session.sync.start() }
        else -> Loading()
    }
    val unknown = cards.orEmpty().filter { it.status == null && it.debt > 0 }
    Page(Modifier.fillMaxSize().testTag("installments-page"), 32.dp) {
        if (groups.isEmpty() && unknown.isEmpty()) item {
            Empty(tr("No debes compras a cuotas ni préstamos. Al registrar una compra con tarjeta puedes decir a cuántas cuotas fue."))
        }
        groups.forEachIndexed { index, group ->
            val currency = group.currency
            item("total $currency") {
                Column(Modifier.padding(horizontal = Edge, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                    if (currency != mainCurrency()) Title(tr("En {nameOf}", "nameOf" to currency.inWords))
                    BigFigure(group.monthly, currency, first = index == 0)
                    Text(tr("Suman tus próximas cuotas, sin los intereses de las tarjetas. En total te falta pagar {amount}.", "amount" to said(group.pending, currency)))
                }
            }
            if (group.purchases.isNotEmpty()) {
                item("cards $currency") { Heading(tr("Compras con tarjeta")) }
                items(group.purchases, { "card ${it.card.accountId} ${it.purchase.transactionId}" }) { (card, purchase) ->
                    PurchaseRow(purchase, currency, Modifier.animateItem(), card)
                }
            }
            if (group.loans.isNotEmpty()) {
                item("loans $currency") { Heading(tr("Préstamos")) }
                items(group.loans, { "loan ${it.id}" }) { loan ->
                    Sheet(Modifier.animateItem().padding(bottom = 12.dp), onClick = { navigator.open(Place.LoanPage(loan.id)) }) {
                        Balance(loan.name, loan.owed, currency)
                        Gauge(loan.progress(), palette.spend)
                        LoanTerm(loan)
                    }
                }
            }
        }
        items(unknown, { "unknown ${it.accountId}" }) { card ->
            Empty(tr("Configura el cupo y el corte para ver las cuotas de esta tarjeta."), action = tr("Configurar {name}", "name" to card.name)) {
                navigator.open(Place.CardPage(card.accountId))
            }
        }
    }
}

@Composable
private fun Heading(text: String) = Title(text, Modifier.padding(horizontal = Edge, vertical = 12.dp))

@Composable
private fun Balance(name: String, cents: Long, currency: Currency) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(name, Modifier.weight(1f))
        Amount(cents, currency)
    }
}

@Composable
fun PurchaseRow(p: PendingPurchase, currency: Currency, modifier: Modifier, card: CardSummary? = null) {
    val navigator = LocalNavigator.current
    val left = p.installmentsLeft
    val total = pluralize(p.installments, "cuota")
    Sheet(modifier.padding(bottom = 12.dp), onClick = if (card == null) null else ({ navigator.open(Place.CardPage(card.accountId)) })) {
        Balance(p.description.ifEmpty { tr("Compra") }, p.pending, currency)
        Gauge(if (p.amount > 0) (p.amount - p.pending).toFloat() / p.amount else 0f, palette.chart())
        Text(
            if (left == 0) tr("La última de {count} ya está cobrada", "count" to total)
            else said(p.installment, currency).let { if (left == 1) tr("Queda {left} de {count} de {amount}", "left" to left, "count" to total, "amount" to it) else tr("Quedan {left} de {count} de {amount}", "left" to left, "count" to total, "amount" to it) },
            fontWeight = Strong,
        )
        val rate = if (p.withInterest) p.annualRate?.let(::rateText) ?: tr("con interés") else tr("sin intereses")
        Muted(
            listOfNotNull(
                listOfNotNull(card?.name, shortDate(p.date), rate).joinToString(", ") + ".",
                if (p.interest > 0) tr("El próximo corte suma {amount} de intereses.", "amount" to said(p.interest, currency)) else null,
                if (p.billed > 0) said(p.billed, currency).let { if (left > 0) tr("Además debes {amount} ya cobrados.", "amount" to it) else tr("Debes {amount} ya cobrados.", "amount" to it) } else null,
                p.ends?.let { tr("La última se paga hasta el {date}.", "date" to shortDate(it)) },
            ).joinToString(" "),
        )
    }
}
