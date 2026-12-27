package io.creies.keel.installments.domain

import io.creies.keel.cards.domain.CardSummary
import io.creies.keel.cards.domain.CardView
import io.creies.keel.cards.domain.PendingPurchase
import io.creies.keel.core.format.Currency
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanDirection

data class CardPurchase(val card: CardSummary, val purchase: PendingPurchase)

data class Installments(
    val currency: Currency,
    val purchases: List<CardPurchase>,
    val loans: List<Loan>,
) {
    /** A final installment already billed is still owed, but will not be charged again. */
    val monthly = purchases.sumOf { (_, p) -> if (p.installmentsLeft > 0) p.installment else 0L } +
        loans.sumOf { minOf(it.installment ?: 0L, it.owed) }
    val pending = purchases.sumOf { it.purchase.pending } + loans.sumOf { it.owed }
}

val PendingPurchase.inInstallments get() = installments > 1

/** Only current cards. A missing detail is not a zero balance. */
fun currentViews(cards: List<CardSummary>, views: Map<String, CardView>): List<CardView>? =
    cards.filter { it.status != null }.map { card ->
        views[card.accountId]?.takeIf { it.detail != null } ?: return null
    }

/** As in web/src/installments/model.ts, group only what the user owes. */
fun installmentsOf(cards: List<CardView>, loans: List<Loan>): List<Installments> {
    val purchases = cards.flatMap { view ->
        view.detail?.purchases.orEmpty().filter { it.inInstallments }.map { CardPurchase(view.summary, it) }
    }.groupBy { it.card.currency }
    val owed = loans.filter { it.direction == LoanDirection.Borrowed && !it.archived && it.owed > 0 }.groupBy { it.currency }
    return (purchases.keys + owed.keys).map { Installments(it, purchases[it].orEmpty(), owed[it].orEmpty()) }
}
