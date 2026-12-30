package io.creies.keel.accounts.ui

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.accounts.domain.NewAccount
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.isTaxed
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.FormModel
import io.creies.keel.session.form.Tools
import io.creies.keel.transactions.domain.Transaction
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
data class AccountForm(
    val kind: AccountKind,
    val name: String = "",
    val currency: Currency = mainCurrency(),
    val chargesGmf: Boolean = false,
    /** Only for a new one. */
    val balance: String = "",
    val date: String = today(),
)

private fun formOf(a: Account?, kind: AccountKind) = if (a == null) AccountForm(kind) else AccountForm(a.kind, a.name, a.currency, a.chargesGmf)

class AccountFormReading(form: AccountForm, val account: Account?) {
    val opening = if (form.balance.isEmpty()) 0L else parseAmount(form.balance)
    val nameError = tr("Escribe el nombre de la cuenta.").takeIf { form.name.isBlank() }
    val balanceError = tr("Ese monto no se puede leer.").takeIf { opening == null }
    val isReady = nameError == null && balanceError == null

    /** Only the currency of the tax pays it. */
    val gmf = form.chargesGmf && isTaxed(form.currency)
}

/** Where the form goes once it did what was asked. */
sealed interface Ending {
    data object Leave : Ending
    data object Stay : Ending

    /** What a new platform holds is added from its page. */
    data class Holdings(val account: String) : Ending

    /** Its initial balance is corrected as what it is, another transaction. */
    data class Opening(val transaction: Transaction) : Ending
}

/** The ways an account is saved, and the transaction with its initial balance. */
class AccountWriter(
    val add: suspend (NewAccount) -> Account, val change: suspend (Account, name: String, kind: AccountKind, chargesGmf: Boolean, archived: Boolean) -> Account,
    val opening: suspend (account: String) -> Transaction?,
)

class EditAccountViewModel(private val place: Place.EditAccount, opened: Account?, accounts: Flow<List<Account>?>, tools: Tools, draft: String?, private val send: AccountWriter) :
    FormModel<AccountForm, AccountFormReading>(tools, AccountForm.serializer(), draft, { formOf(opened, place.kind) }) {
    private val first = opened
    private val accounts = accounts.whileOpen()

    /** Of the last thing that went well. */
    var ending: Ending = Ending.Leave
        private set

    init {
        follow(this.accounts)
    }

    override fun read(form: AccountForm) = AccountFormReading(form, if (place.isNew) null else accounts.value?.find { it.id == place.id } ?: first)

    fun save() {
        val (form, read) = state.value
        submit.save(read.isReady) {
            val name = form.name.trim()
            if (read.account == null) send.add(NewAccount(place.id, name, form.kind, form.currency, read.gmf, read.opening!!, form.date))
            else send.change(read.account, name, form.kind, read.gmf, read.account.archived)
            ending = if (place.isNew && form.kind == AccountKind.Investment) Ending.Holdings(place.id) else Ending.Leave
            notices.say(tr("Cuenta guardada"))
        }
    }

    fun archive(a: Account) {
        val (form, read) = state.value
        submit.save(read.isReady) {
            send.change(a, form.name.trim(), form.kind, read.gmf, !a.archived)
            ending = Ending.Leave
            notices.say(if (a.archived) tr("Cuenta reactivada") else tr("Cuenta archivada"))
        }
    }

    fun fixOpening(a: Account) = submit.save(isReady = true) {
        val found = send.opening(a.id)
        ending = if (found == null) Ending.Stay else Ending.Opening(found)
        if (found == null) notices.say(tr("Esta cuenta empezó en cero, sin saldo inicial."))
    }
}
