package io.creies.keel.bank.domain

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.bank.tell
import io.creies.keel.banker.domain.Proposal
import io.creies.keel.banker.domain.ProposalStatus
import io.creies.keel.categories.domain.Category
import io.creies.keel.core.format.dayOf
import io.creies.keel.core.format.daysBetween
import io.creies.keel.core.format.toInput
import io.creies.keel.core.language.tr
import io.creies.keel.transactions.domain.EntryRole
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.Reading
import io.creies.keel.transactions.domain.Suggestions
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import kotlin.math.abs

/** Those a bank can notify something about. */
fun notifiable(accounts: List<Account>) = accounts.filter { !it.archived && it.kind != AccountKind.Loan && it.kind != AccountKind.Investment }

/** The account of a product: the one chosen the last time or, before that, the one its name suggests. */
fun accountOf(source: String, accounts: List<Account>, memory: Memory): Account? {
    val open = notifiable(accounts)
    open.find { it.id == memory.account(source) }?.let { return it }
    val brand = when (source) {
        "RappiCard", "RappiPay", "RappiCuenta" -> "rappi"
        "Nu", "Nu crédito", "Nu cuenta" -> """\bnu(?:bank)?\b"""
        else -> """(?<!\p{L})${Regex.escape(source)}(?!\p{L})"""
    }.toRegex(RegexOption.IGNORE_CASE)
    val named = open.filter { brand.containsMatchIn(it.name) }
    return when (source) {
        "RappiCard", "Nu crédito" -> named.singleOrNull { it.kind == AccountKind.Card }
        "RappiPay", "RappiCuenta", "Nu cuenta" -> named.singleOrNull { it.kind != AccountKind.Card }
        else -> named.singleOrNull()
    }
}

/** The form with everything that is known. The user confirms it, corrected or not. */
fun formOf(n: Notice, accounts: List<Account>, memory: Memory, suggestions: Suggestions?): Form {
    val base = Form(id = n.transaction, date = dayOf(n.at / 1000), notice = n.id)
    val m = when (val told = n.read()) {
        is Told.Moved -> told.movement
        is Told.Unclear -> return base.copy(amount = told.amount?.let(::toInput).orEmpty())
        Told.Nothing -> return base
    }
    val account = accountOf(m.source, accounts, memory)
    val known = memory.of(m)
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

/** Those with the same amount and account, a few days away at most: it may be already recorded. */
fun similarTo(id: String, account: String, cents: Long, date: String, list: List<Transaction>, days: Int = 3): List<Transaction> = list.filter { t ->
    t.id != id && abs(daysBetween(t.date, date)) <= days &&
        t.entries.filter { it.role == EntryRole.Main && it.accountId == account }.let { own -> own.isNotEmpty() && abs(own.sumOf { it.amount }) == cents }
}

/** What can be recorded without asking: only what the user already explained, and leaves no doubt. */
fun automaticOf(n: Notice, accounts: List<Account>, categories: List<Category>, memory: Memory, recorded: List<Transaction>): TransactionInput? {
    val m = n.movement?.takeIf { !it.refund } ?: return null
    val concept = memory.of(m)?.takeIf { it.automatic } ?: return null
    // Guessing it by its name is enough to propose, not to record.
    val account = accountOf(m.source, accounts, memory)?.takeIf { it.id == memory.account(m.source) && it.currency == m.currency } ?: return null
    if (concept.category != null && categories.none { it.id == concept.category && !it.archived }) return null
    val form = formOf(n, accounts, memory, null)
    if (similarTo(n.transaction, account.id, m.amount, form.date, recorded, days = 0).isNotEmpty()) return null
    val read = Reading(form, accounts, categories, null)
    return read.input().takeIf { read.isReady && read.closed.isEmpty() && it.accountId == account.id && it.amount == m.amount }
}

/** What to tell the Banker about it, besides what the user explains. */
fun about(n: Notice, account: Account?, explanation: String): String {
    val was = tr("Esto fue: {explanation}", "explanation" to explanation)
    val m = n.movement ?: return tr("Aviso de {source}", "source" to n.app.label) + "\n«${n.text}»\n$was"
    val kind = if (m.refund) tr("Devolución") else m.kind.label
    val where = account?.let { " " + tr("Cuenta: {name}.", "name" to it.name) }.orEmpty()
    val said = tr("{kind} de {amount}, el {date}.", "kind" to kind, "amount" to "${toInput(m.amount)} ${m.currency.name}", "date" to dayOf(n.at / 1000))
    return "${tr("Aviso de {source}", "source" to m.source)}: ${m.place.ifEmpty { tr("sin comercio") }}\n$said$where\n$was"
}

sealed interface Outcome {
    data class Recorded(val input: TransactionInput) : Outcome
    data object Reopened : Outcome
}

/** What came out of explaining it: the proposals may also be confirmed, corrected or undone from the web. */
fun outcomeOf(n: Notice, proposals: List<Proposal>): Outcome? {
    val confirmed = proposals.filter { it.status == ProposalStatus.Confirmed }
    val saved = n.saved
    val now = when {
        !n.done -> confirmed.find { abs(it.data.amount) == n.movement?.amount } ?: confirmed.singleOrNull()
        saved == null -> null
        else -> when (proposals.find { it.id == saved.id }?.status) {
            ProposalStatus.Undone -> return Outcome.Reopened
            // Another one corrected it, or that correction was undone.
            ProposalStatus.Replaced, ProposalStatus.Cancelled -> confirmed.lastOrNull()
            else -> null
        }
    }
    return now?.takeIf { it.data != saved }?.let { Outcome.Recorded(it.data) }
}

/** «¿Qué fue este pago?» */
val Movement.asked get() = if (kind == TransactionKind.Income) tr("este ingreso") else if (refund) tr("esta devolución") else tr("este pago")

val Movement.said get() = if (kind == TransactionKind.Income) tr("Ingreso") else if (refund) tr("Devolución") else tr("Gasto")
