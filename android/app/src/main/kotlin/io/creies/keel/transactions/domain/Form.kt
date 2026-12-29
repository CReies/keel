package io.creies.keel.transactions.domain

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.categories.domain.inOrder
import io.creies.keel.core.format.isTaxed
import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import kotlin.math.abs
import kotlinx.serialization.Serializable

@Serializable
data class SplitForm(val key: String, val category: String?, val amount: String)

/** What is typed about a transaction that touches a card. */
@Serializable
data class CardForm(
    val nature: CardNature = CardNature.Purchase,
    val installments: String = "1",
    /** Deferring usually costs: it is the default as soon as there is more than one. */
    val withInterest: Boolean = true,
    val rate: String = "",
    val target: String? = null,
)

/** Which side of the card the transaction is on. */
enum class CardUse { Expense, Refund, Payment, Withdrawal }

private val CHARGES = listOf(CardNature.Purchase, CardNature.Advance, CardNature.Fee, CardNature.Interest, CardNature.LateInterest)

fun natureOf(use: CardUse, d: CardForm): CardNature = when (use) {
    CardUse.Payment -> CardNature.Payment
    CardUse.Refund -> CardNature.Refund
    CardUse.Withdrawal -> CardNature.Advance
    CardUse.Expense -> if (d.nature in CHARGES) d.nature else CardNature.Purchase
}

fun isDeferrable(use: CardUse, d: CardForm) = natureOf(use, d).let { it == CardNature.Purchase || it == CardNature.Advance }

fun installmentsOf(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..120 }

private val RATE = Regex("""^\d{1,3}(\.\d{1,4})?$""")
fun parseRate(text: String): String? = text.trim().removeSuffix("%").trimEnd().replace(',', '.').takeIf(RATE::matches)

/** What is typed in the form. It is kept as text, so it survives the phone closing the app halfway. */
@Serializable
data class Form(
    val id: String = newId(),
    val kind: TransactionKind = TransactionKind.Expense,
    val amount: String = "",
    val account: String? = null,
    val target: String? = null,
    val toAmount: String = "",
    val date: String = today(),
    val toDate: String? = null,
    val category: String? = null,
    val splits: List<SplitForm> = emptyList(),
    val refund: Boolean = false,
    val description: String = "",
    val note: String = "",
    val tags: String = "",
    /** Without choosing, that of the account. */
    val gmf: Boolean? = null,
    val card: CardForm = CardForm(),
    /** The one being edited. */
    val original: Transaction? = null,
    /** It comes from the assistant: saving it confirms it. */
    val proposal: Boolean = false,
    /** It comes from a notification of the bank: saving it takes it out of those to be reviewed. */
    val notice: String? = null,
) {
    /** Still on this phone only. */
    val isWaiting get() = original?.version == 0L && !proposal
    val isNew get() = original == null

    fun ofKind(k: TransactionKind) = copy(kind = k, category = null, splits = emptyList(), refund = false)

    /** Types a description, and brings what went with it the last time. */
    fun describedAs(text: String, suggestions: Suggestions?): Form {
        val next = copy(description = text)
        val before = suggestions?.descriptions?.firstOrNull { it.description == text && it.kind == kind }
        if (before == null || !isNew) return next
        return next.copy(category = category ?: before.categoryId, account = account ?: before.accountId)
    }
}

fun formOf(m: Transaction, proposal: Boolean = false): Form {
    val main = m.entries.filter { it.role == EntryRole.Main }
    val source = main.firstOrNull()
    val arrival = main.getOrNull(1).takeIf { m.kind == TransactionKind.Transfer }
    val divided = arrival == null && main.size > 1
    // The sign that subtracts from an expense or an income means it is a refund.
    val own = if (m.kind == TransactionKind.Expense) -1 else 1
    val total = main.sumOf { it.amount } * own
    val refund = arrival == null && !m.kind.isSigned && total < 0
    return Form(
        id = m.id,
        kind = m.kind,
        amount = toInput(if (arrival != null) abs(source!!.amount) else if (m.kind.isSigned) total else abs(total)),
        account = source?.accountId,
        target = arrival?.accountId,
        toAmount = arrival?.let { toInput(it.amount) }.orEmpty(),
        date = m.date,
        toDate = arrival?.date,
        category = source?.categoryId.takeIf { !divided },
        splits = if (divided) main.map { SplitForm(newId(), it.categoryId, toInput(it.amount * own * (if (refund) -1 else 1))) } else emptyList(),
        refund = refund,
        description = m.description,
        note = m.note,
        tags = m.tags.joinToString(", "),
        gmf = m.entries.any { it.role == EntryRole.Gmf },
        card = m.card?.let {
            CardForm(it.nature, it.installments.toString(), if (it.installments > 1) it.withInterest else true, it.annualRate?.let(::localDecimals).orEmpty(), it.targetId)
        } ?: CardForm(),
        original = m,
        proposal = proposal,
    )
}

/** What the form means with the accounts there are: what it shows, what is missing and what is sent. */
class Reading(val form: Form, all: List<Account>, categories: List<Category>, private val suggestions: Suggestions?) {
    private val own = form.original?.entries.orEmpty().mapTo(HashSet()) { it.accountId }
    val isTransfer = form.kind == TransactionKind.Transfer

    val accounts = all.filter { (!it.archived && (isTransfer || it.kind != AccountKind.Loan)) || it.id in own }
    val account: Account? =
        accounts.find { it.id == form.account }
            ?: accounts.find { it.id == suggestions?.accountId && it.id != form.target }
            ?: accounts.find { it.id != form.target }
            ?: accounts.firstOrNull()
    val targets = accounts.filter { it.id != account?.id }
    val target: Account? = if (isTransfer) targets.find { it.id == form.target } ?: targets.firstOrNull() else null
    val currency = account?.currency ?: mainCurrency()
    val changesCurrency = target != null && target.currency != currency

    /** What already paid it keeps it, even if there is no tax anymore. */
    val paysGmf = (form.kind == TransactionKind.Expense || isTransfer) && !form.refund &&
        (isTaxed(account?.currency) || form.original?.entries.orEmpty().any { it.role == EntryRole.Gmf }) &&
        (account?.kind != AccountKind.Card || account.chargesGmf)
    val gmf = paysGmf && (form.gmf ?: account?.chargesGmf ?: false)

    /** Income on a card is money it gives back; adjustments keep what they already were. */
    val cardUse: CardUse? = when {
        target?.kind == AccountKind.Card -> CardUse.Payment
        account?.kind != AccountKind.Card -> null
        isTransfer -> CardUse.Withdrawal
        form.kind == TransactionKind.Income -> if (form.original?.card?.nature == CardNature.Payment) CardUse.Payment else CardUse.Refund
        form.kind == TransactionKind.Expense -> if (form.refund) CardUse.Refund else CardUse.Expense
        else -> null
    }
    val card: Account? = if (cardUse == CardUse.Payment && isTransfer) target else account.takeIf { cardUse != null }
    private val defers = cardUse != null && isDeferrable(cardUse, form.card)

    val value = parseAmount(form.amount)
    val toValue = parseAmount(form.toAmount)
    val isSplit = form.kind.hasCategory && form.splits.isNotEmpty()
    private val splitAmounts = form.splits.map { parseAmount(it.amount) }

    /** What is left to share out among the parts. */
    val remaining = (value ?: 0) - splitAmounts.sumOf { it ?: 0 }

    val amountError = tr("Escribe el monto.").takeIf { value == null || (value == 0L && form.kind != TransactionKind.Opening) }
    val targetError = tr("Necesitas otra cuenta para transferir.").takeIf { isTransfer && target == null }
    val toAmountError = tr("Escribe cuánto llegó.").takeIf { changesCurrency && (toValue ?: 0) == 0L }
    val splitsError = when {
        !isSplit -> null
        splitAmounts.any { it == null || it == 0L } -> tr("Escribe el monto de cada parte.")
        remaining != 0L -> tr("Las partes deben sumar el monto total.")
        else -> null
    }
    val installmentsError = tr("Entre 1 y 120 cuotas.").takeIf { defers && installmentsOf(form.card.installments) == null }
    val rateError = tr("Escribe un porcentaje, como {number}.", "number" to localDecimals("25.5")).takeIf { defers && form.card.rate.isNotBlank() && parseRate(form.card.rate) == null }
    val isReady = account != null &&
        listOfNotNull(amountError, targetError, toAmountError, splitsError, installmentsError, rateError).isEmpty()

    /** Those reconciled with the bank past this date. */
    val closed = listOfNotNull(account, target).filter { it.closedUntil != null && form.date <= it.closedUntil }

    private val ofKind = categories.filter { it.kind == (if (form.kind == TransactionKind.Income) CategoryKind.Income else CategoryKind.Expense) && !it.system && (!it.archived || it.id == form.category) }
    val categories = inOrder(ofKind)

    /** One tap away: the most used and the chosen one. */
    val quick: List<Category> = run {
        val byId = ofKind.associateBy { it.id }
        val parents = ofKind.mapTo(HashSet()) { it.parentId }
        val used = suggestions?.categories.orEmpty().mapNotNull(byId::get)
        val first = (used + ofKind.filter { it.id !in parents }).distinct().take(6)
        val chosen = byId[form.category]
        if (chosen == null || chosen in first) first else first.take(5) + chosen
    }

    fun input(): TransactionInput {
        val sign = if (form.refund && form.kind.hasCategory) -1 else 1
        return TransactionInput(
            id = form.id,
            date = form.date,
            kind = form.kind,
            accountId = account!!.id,
            toAccountId = target?.id,
            amount = value!! * sign,
            toAmount = toValue.takeIf { changesCurrency },
            categoryId = form.category.takeIf { form.kind.hasCategory && !isSplit },
            description = form.description.trim(),
            note = form.note.trim(),
            tags = form.tags.split(",").map(String::trim).filter(String::isNotEmpty),
            chargesGmf = gmf,
            splits = if (isSplit) form.splits.mapIndexed { i, s -> Split(s.category, splitAmounts[i]!! * sign) } else emptyList(),
            toDate = form.toDate.takeIf { isTransfer && it != form.date },
            card = cardUse?.let(::cardDetail),
        )
    }

    /** It keeps what the bank said of a purchase in one installment. */
    private fun cardDetail(use: CardUse): CardDetail {
        val d = form.card
        val nature = natureOf(use, d)
        val before = form.original?.card
        val installments = if (defers) installmentsOf(d.installments) ?: 1 else 1
        val single = before != null && before.installments == 1 && before.nature == nature && before.withInterest
        val interest = if (defers && (installments > 1 || nature == CardNature.Advance)) d.withInterest else single
        return CardDetail(
            nature = nature,
            installments = installments,
            withInterest = interest,
            annualRate = if (interest) parseRate(d.rate) else null,
            targetId = d.target.takeIf { use == CardUse.Payment || use == CardUse.Refund },
        )
    }
}
