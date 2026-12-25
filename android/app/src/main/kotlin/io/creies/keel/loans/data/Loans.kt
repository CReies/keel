package io.creies.keel.loans.data

import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.Store
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanEdit
import io.creies.keel.loans.domain.LoanPayment
import io.creies.keel.loans.domain.NewLoan
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer

/** The loans, also kept on the phone. */
class Loans(store: Store, private val api: LoansApi) {
    private val kept = Kept(store, "loans", ListSerializer(Loan.serializer()), api::loans)

    val all: StateFlow<List<Loan>?> = kept.value

    fun restore() = kept.restore()

    suspend fun refresh() {
        kept.refresh()
    }

    fun forget() = kept.forget()

    suspend fun add(d: NewLoan) = saw(api.addLoan(d))
    suspend fun change(id: String, d: LoanEdit) = saw(api.changeLoan(id, d))
    suspend fun pay(id: String, d: LoanPayment) = saw(api.payLoan(id, d))
    suspend fun forgetPayment(id: String, transaction: String) = saw(api.forgetPayment(id, transaction))
    suspend fun setInterest(id: String, transaction: String, interest: Long, interestId: String) = saw(api.setInterest(id, transaction, interest, interestId))

    suspend fun delete(l: Loan) {
        api.deleteLoan(l)
        kept.change { all -> all.filter { it.id != l.id } }
    }

    /** What Keel answered to a change. */
    private fun saw(l: Loan) {
        kept.change { all -> if (all.any { it.id == l.id }) all.map { if (it.id == l.id) l else it } else all + l }
    }
}
