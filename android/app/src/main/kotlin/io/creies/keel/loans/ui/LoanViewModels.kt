package io.creies.keel.loans.ui

import io.creies.keel.accounts.domain.Account
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.loans.domain.InterestForm
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanEdit
import io.creies.keel.loans.domain.LoanForm
import io.creies.keel.loans.domain.LoanMovement
import io.creies.keel.loans.domain.LoanPayment
import io.creies.keel.loans.domain.LoanReading
import io.creies.keel.loans.domain.NewLoan
import io.creies.keel.loans.domain.PayForm
import io.creies.keel.loans.domain.PayReading
import io.creies.keel.loans.domain.formOf
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.DELETE
import io.creies.keel.session.form.FormModel
import io.creies.keel.session.form.PageModel
import io.creies.keel.session.form.Tools
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

const val ARCHIVE = "archive"

/** The money may already be in an account: then it is said whether it is the same. */
private const val ALREADY = "loan_money_recorded"

/** What is done with a loan from its page. */
class LoanViewModel(
    tools: Tools, private val change: suspend (id: String, LoanEdit) -> Unit, private val sendDelete: suspend (Loan) -> Unit,
    private val sendForget: suspend (id: String, transaction: String) -> Unit,
) : PageModel(tools) {
    fun archive(l: Loan, archived: Boolean) = tasks.run(ARCHIVE) {
        change(l.id, LoanEdit(l.version, l.name, l.annual, l.due, archived))
        notices.say(if (archived) tr("Préstamo archivado") else tr("Préstamo reactivado"))
    }

    fun delete(l: Loan) = tasks.run(DELETE) {
        sendDelete(l)
        notices.say(tr("{name} eliminado", "name" to l.name))
    }

    /** Each payment on its own. */
    fun forget(l: Loan, payment: String) = tasks.run(payment) {
        sendForget(l.id, payment)
        notices.say(tr("Abono quitado"))
    }
}

class EditLoanViewModel(
    private val place: Place.EditLoan, private val loans: StateFlow<List<Loan>?>, accounts: Flow<List<Account>?>, tools: Tools, draft: String?,
    private val add: suspend (NewLoan) -> Unit, private val change: suspend (id: String, LoanEdit) -> Unit,
) : FormModel<LoanForm, LoanReading>(tools, LoanForm.serializer(), draft, { formOf(loans.value?.find { it.id == place.id && !place.isNew }) }) {
    val accounts = accounts.whileOpen()

    init {
        follow(loans, this.accounts)
    }

    override fun read(form: LoanForm) =
        LoanReading(form, loans.value?.find { it.id == place.id && !place.isNew }, place.isNew, accounts.value.orEmpty())

    fun save() {
        val read = state.value.read
        submit.save(read.isReady) {
            try {
                if (read.loan != null) change(place.id, read.edit(read.loan)) else add(read.new(place.id))
            } catch (e: ApiError) {
                if (e.code == ALREADY) note { copy(isRepeated = true) }
                throw e
            }
            notices.say(tr("Préstamo guardado"))
        }
    }
}

class PayLoanViewModel(
    private val opened: Loan, private val loans: StateFlow<List<Loan>?>, accounts: Flow<List<Account>?>, tools: Tools, draft: String?,
    private val pay: suspend (id: String, LoanPayment) -> Unit,
) : FormModel<PayForm, PayReading>(tools, PayForm.serializer(), draft, { PayForm() }) {
    private val accounts = accounts.whileOpen()

    init {
        follow(loans, this.accounts)
    }

    override fun read(form: PayForm) = PayReading(form, loans.value?.find { it.id == opened.id } ?: opened, accounts.value.orEmpty())

    fun save() {
        val read = state.value.read
        submit.save(read.isReady) {
            try {
                pay(opened.id, read.payment())
            } catch (e: ApiError) {
                if (e.code == ALREADY) note { copy(isRepeated = true) }
                throw e
            }
            notices.say(tr("Abono registrado"))
        }
    }
}

class LoanInterestViewModel(
    private val place: Place.LoanInterest, movement: LoanMovement?, tools: Tools, draft: String?,
    private val send: suspend (id: String, transaction: String, interest: Long, interestId: String) -> Unit,
) : FormModel<InterestForm, Long?>(tools, InterestForm.serializer(), draft, { formOf(movement) }) {
    init {
        follow()
    }

    override fun read(form: InterestForm) = form.value

    fun save() {
        val (form, value) = state.value
        submit.save(value != null) {
            send(place.loan, place.payment, value!!, form.id)
            notices.say(tr("Intereses guardados"))
        }
    }
}
