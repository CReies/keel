package io.creies.keel.offline

import io.creies.keel.accounts.domain.Account
import io.creies.keel.api.Candidate
import io.creies.keel.api.Entry
import io.creies.keel.api.EntryRole
import io.creies.keel.api.Transaction
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.TransactionKind
import io.creies.keel.core.network.ErrorDetail
import kotlinx.serialization.Serializable

/** The date of a schedule that a transaction answers. Keel keeps a single answer for each date. */
@Serializable
data class Occurrence(
    val schedule: String,
    val due: String,
    /** The amount becomes the price from here on. */
    val updatePrice: Boolean = false,
    /** Similar transactions the user already said are not this one. */
    val others: List<String> = emptyList(),
    /** One that appeared meanwhile, perhaps from the bank: the user says whether it is this one. */
    val similar: Candidate? = null,
) {
    /** The same one for the same date: confirming it twice here is confirming it once. */
    val id get() = "$schedule $due"
}

/** A transaction recorded here that Keel has not confirmed. */
data class Queued(
    val id: String,
    val input: TransactionInput,
    /** Changes on every edit: what was sent is only forgotten if it is still the same. */
    val revision: String,
    /** It may have arrived even if no answer did. */
    val attempted: Boolean = false,
    /** Removed here. If it had arrived, it is deleted there too. */
    val discarded: Boolean = false,
    /** Keel rejected it: it waits for a correction. */
    val error: ErrorDetail? = null,
    /** The one Keel has, if it was changed there meanwhile. */
    val theirs: Transaction? = null,
    /** It answers a schedule: Keel creates the transaction with its own identifier. */
    val occurrence: Occurrence? = null,
) {
    val isSendable get() = discarded || (error == null && theirs == null && occurrence?.similar == null)

    /** Keel does not have it yet. */
    val isWaiting get() = !discarded && theirs == null && occurrence?.similar == null
}

/** 4 for every 1,000, rounded to the cent. The server calculates it again when it arrives. */
fun gmfOf(amount: Long): Long = (maxOf(0, amount) * 4 + 500) / 1000

/** The entries it will have in Keel. Only to show it meanwhile: the form already validated it. */
fun entriesOf(d: TransactionInput): List<Entry> {
    val sign = if (d.kind == TransactionKind.Expense) -1 else 1
    val main = when {
        d.kind == TransactionKind.Transfer -> listOf(
            Entry(d.accountId, -d.amount),
            Entry(d.toAccountId.orEmpty(), d.toAmount ?: d.amount, date = d.toDate),
        )
        d.splits.isNotEmpty() -> d.splits.map { Entry(d.accountId, sign * it.amount, categoryId = it.categoryId) }
        else -> listOf(Entry(d.accountId, sign * d.amount, categoryId = d.categoryId))
    }
    val pays = d.chargesGmf && (d.kind == TransactionKind.Expense || d.kind == TransactionKind.Transfer)
    val gmf = if (pays) gmfOf(d.amount) else 0
    return if (gmf > 0) main + Entry(d.accountId, -gmf, EntryRole.Gmf, "gmf") else main
}

/** As a transaction of Keel, to list and edit it. Version zero says it is only here. */
fun asTransaction(d: TransactionInput) = Transaction(
    id = d.id, date = d.date, kind = d.kind, description = d.description, note = d.note, tags = d.tags,
    version = 0, entries = entriesOf(d), card = d.card,
)

/** The balances with what is still to be sent, up to today. */
fun withQueued(accounts: List<Account>, queued: List<Queued>, today: String): List<Account> {
    val change = HashMap<String, Long>()
    for (q in queued.filter { it.isWaiting }) {
        for (e in entriesOf(q.input)) {
            if ((e.date ?: q.input.date) <= today) change.merge(e.accountId, e.amount, Long::plus)
        }
    }
    if (change.isEmpty()) return accounts
    return accounts.map { a -> change[a.id]?.let { a.copy(balance = a.balance + it, value = a.value + it) } ?: a }
}
