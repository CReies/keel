package io.creies.keel.importing.domain

import io.creies.keel.core.format.addDays

fun readingFor(p: ProductStatements, account: String) = Reading(
    account, p.product, p.statements.flatMap { it.rows }, p.statements.map { Cutoff(it.to, it.finalBalance) }, cards = p.statements.mapNotNull { it.card },
)

/** The balance and date a new account starts with so that the first statement matches. */
fun openingFor(s: Statement): Pair<Long, String> =
    s.finalBalance - s.unexplained - s.rows.sumOf { it.amount } to if (s.rows.isEmpty()) s.to else addDays(s.from, -1)
