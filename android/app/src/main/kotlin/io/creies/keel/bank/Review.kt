package io.creies.keel.bank

import io.creies.keel.api.Account
import io.creies.keel.api.AccountKind
import io.creies.keel.api.EntryRole
import io.creies.keel.api.Suggestions
import io.creies.keel.api.Transaction
import io.creies.keel.shared.dayOf
import io.creies.keel.shared.daysBetween
import io.creies.keel.shared.toInput
import io.creies.keel.transactions.Form
import kotlin.math.abs

/** The account of a product: the one chosen the last time or, before that, the one its name suggests. */
fun accountOf(source: String, accounts: List<Account>, desk: Desk): Account? {
    val open = accounts.filter { !it.archived && it.kind != AccountKind.Loan && it.kind != AccountKind.Investment }
    open.find { it.id == desk.accounts[source] }?.let { return it }
    val brand = if (source.startsWith("Rappi")) Regex("rappi", RegexOption.IGNORE_CASE) else Regex("""\bnu(?:bank)?\b""", RegexOption.IGNORE_CASE)
    val named = open.filter { brand.containsMatchIn(it.name) }
    return when (source) {
        "RappiCard", "Nu crédito" -> named.singleOrNull { it.kind == AccountKind.Card }
        "RappiPay", "RappiCuenta", "Nu cuenta" -> named.singleOrNull { it.kind != AccountKind.Card }
        else -> named.singleOrNull()
    }
}

/** The form with everything that is known. The user confirms it, corrected or not. */
fun formOf(n: Notice, accounts: List<Account>, desk: Desk, suggestions: Suggestions?): Form {
    val base = Form(id = n.transaction, date = dayOf(n.at / 1000), notice = n.id)
    val m = when (val told = n.read()) {
        is Told.Moved -> told.movement
        is Told.Unclear -> return base.copy(amount = told.amount?.let(::toInput).orEmpty())
        Told.Nothing -> return base
    }
    val account = accountOf(m.source, accounts, desk)
    val known = desk.places[placeKey(m.place)]
    val used = suggestions?.descriptions?.firstOrNull { it.kind == m.kind && it.description.equals(m.place, ignoreCase = true) }
    return base.copy(
        kind = m.kind,
        refund = m.refund,
        // In another currency, the account is charged an amount that the notification does not say.
        amount = if (account == null || account.currency == m.currency) toInput(m.amount) else "",
        account = account?.id,
        description = known?.description ?: used?.description ?: tidyPlace(m.place),
        category = if (known != null) known.category else used?.categoryId,
    )
}

/** Those with the same amount and account, three days away at most: it may be already recorded. */
fun similarTo(id: String, account: String, cents: Long, date: String, list: List<Transaction>): List<Transaction> = list.filter { t ->
    t.id != id && abs(daysBetween(t.date, date)) <= 3 &&
        t.entries.filter { it.role == EntryRole.Main && it.accountId == account }.let { own -> own.isNotEmpty() && abs(own.sumOf { it.amount }) == cents }
}
