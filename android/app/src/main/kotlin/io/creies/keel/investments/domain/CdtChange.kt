package io.creies.keel.investments.domain

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.cashAccounts
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import kotlinx.serialization.Serializable

/** What the form of a CDT asks Keel for. */
sealed interface CdtChange {
    val name: String
    val terms: CdtTerms

    /** What was imported is already inside, without [funding]. */
    data class Add(val id: String, val holder: Holder, override val name: String, override val terms: CdtTerms, val funding: Funding?) : CdtChange

    /** The new one starts with what [before] gave. */
    data class Renew(val before: Cdt, val id: String, val date: String, val amount: Long, override val name: String, override val terms: CdtTerms) : CdtChange
    data class Edit(val before: Cdt, override val name: String, override val terms: CdtTerms) : CdtChange
}

/** What the form of a CDT means. Without a [before] it is a new one. */
class CdtFormReading(private val form: CdtForm, private val before: Cdt?, private val isRenewing: Boolean, accounts: List<Account>) {
    val holder = HolderReading(form.holder, accounts)
    val read = CdtReading(form, isNew = before == null, isRenewing, holder)
    private val sources = cashAccounts(accounts, holder.currency)

    /** For a new account, the money comes from a bank; in the others it is already inside. */
    val source: Account? = if (form.hasSource) sources.find { it.id == form.source } else if (holder.chosen != null) null else sources.firstOrNull()

    fun change(id: String): CdtChange {
        val name = form.name.trim()
        return when {
            before == null -> CdtChange.Add(id, holder.holder(), name, read.terms(), source?.let { Funding(form.transaction, it.id, it.chargesGmf) })
            isRenewing -> CdtChange.Renew(before, id, form.opened, read.got!!, name, read.terms())
            else -> CdtChange.Edit(before, name, read.terms())
        }
    }
}

/** What is typed about the interest or the end of a CDT. */
@Serializable
data class ReceiveForm(
    val id: String = newId(),
    val amount: String,
    val date: String,
    /** Whether something was chosen: until then it is the first account. */
    val hasChosen: Boolean = false,
    val account: String? = null,
)

/** Of the payment of a date or, without one, of the end. */
fun receiveFormOf(c: Cdt, payment: String?) = ReceiveForm(
    amount = toInput(if (payment == null) c.atMaturity else c.pending.find { it.date == payment }?.interest?.net ?: 0),
    date = minOf(payment ?: c.terms.maturity, today()),
)

class ReceiveReading(private val form: ReceiveForm, holder: InvestmentAccount, accounts: List<Account>) {
    private val value = parseAmount(form.amount)?.takeIf { it > 0 }
    val to = if (form.hasChosen) form.account else cashAccounts(accounts, holder.currency).firstOrNull()?.id
    val amountError = tr("Escribe cuánto recibiste.").takeIf { value == null }

    fun receipt() = CdtReceipt(form.date, value!!, form.id, to)
}
