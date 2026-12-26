package io.creies.keel.installments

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
import io.creies.keel.LocalKeel
import io.creies.keel.LocalNavigator
import io.creies.keel.Place
import io.creies.keel.api.CardSummary
import io.creies.keel.api.Currency
import io.creies.keel.api.PendingPurchase
import io.creies.keel.cards.rateText
import io.creies.keel.loans.LoanTerm
import io.creies.keel.loans.progress
import io.creies.keel.shared.Amount
import io.creies.keel.shared.BigFigure
import io.creies.keel.shared.Edge
import io.creies.keel.shared.Empty
import io.creies.keel.shared.Gauge
import io.creies.keel.shared.Header
import io.creies.keel.shared.Loading
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Page
import io.creies.keel.shared.Sheet
import io.creies.keel.shared.Strong
import io.creies.keel.shared.Title
import io.creies.keel.shared.palette
import io.creies.keel.shared.pluralize
import io.creies.keel.shared.said
import io.creies.keel.shared.shortDate

@Composable
fun InstallmentsScreen() {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val cards by keel.agenda.cards.collectAsState()
    val views by keel.agenda.views.collectAsState()
    val loans by keel.plans.loans.collectAsState()
    val failure by keel.failure.collectAsState()
    val connection by keel.connection.collectAsState()
    Header("Cuotas", onBack = navigator::back)
    val groups = remember(cards, views, loans) {
        val current = currentViews(cards ?: return@remember null, views) ?: return@remember null
        installmentsOf(current, loans ?: return@remember null)
    }
    if (groups == null) return when {
        !connection.online -> Empty("Falta descargar los préstamos o el detalle de las tarjetas. Se verá cuando haya conexión.")
        failure != null -> Empty(failure?.message.orEmpty(), action = "Reintentar") { keel.sync() }
        else -> Loading()
    }
    val unknown = cards.orEmpty().filter { it.status == null && it.debt > 0 }
    Page(Modifier.fillMaxSize().testTag("installments-page"), 32.dp) {
        if (groups.isEmpty() && unknown.isEmpty()) item {
            Empty("No debes compras a cuotas ni préstamos. Al registrar una compra con tarjeta puedes decir a cuántas cuotas fue.")
        }
        groups.forEachIndexed { index, group ->
            val currency = group.currency
            item("total $currency") {
                Column(Modifier.padding(horizontal = Edge, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                    if (currency != Currency.COP) Title("En ${currency.label.lowercase()}")
                    BigFigure(group.monthly, currency, first = index == 0)
                    Text("Suman tus próximas cuotas, sin los intereses de las tarjetas. En total te falta pagar ${said(group.pending, currency)}.")
                }
            }
            if (group.purchases.isNotEmpty()) {
                item("cards $currency") { Heading("Compras con tarjeta") }
                items(group.purchases, { "card ${it.card.accountId} ${it.purchase.transactionId}" }) { (card, purchase) ->
                    PurchaseRow(purchase, currency, Modifier.animateItem(), card)
                }
            }
            if (group.loans.isNotEmpty()) {
                item("loans $currency") { Heading("Préstamos") }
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
            Empty("Configura el cupo y el corte para ver las cuotas de esta tarjeta.", action = "Configurar ${card.name}") {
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
        Balance(p.description.ifEmpty { "Compra" }, p.pending, currency)
        Gauge(if (p.amount > 0) (p.amount - p.pending).toFloat() / p.amount else 0f, palette.chart())
        Text(
            if (left == 0) "La última de $total ya está cobrada"
            else "${if (left == 1) "Queda" else "Quedan"} $left de $total de ${said(p.installment, currency)}",
            fontWeight = Strong,
        )
        val rate = if (p.withInterest) p.annualRate?.let(::rateText) ?: "con interés" else "sin intereses"
        Muted(
            listOfNotNull(
                listOfNotNull(card?.name, shortDate(p.date), rate).joinToString(", ") + ".",
                if (p.interest > 0) "El próximo corte suma ${said(p.interest, currency)} de intereses." else null,
                if (p.billed > 0) "${if (left > 0) "Además debes" else "Debes"} ${said(p.billed, currency)} ya cobrados." else null,
                p.ends?.let { "La última se paga hasta el ${shortDate(it)}." },
            ).joinToString(" "),
        )
    }
}
