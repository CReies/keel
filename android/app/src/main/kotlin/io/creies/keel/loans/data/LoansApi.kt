package io.creies.keel.loans.data

import io.creies.keel.core.network.Http
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanEdit
import io.creies.keel.loans.domain.LoanPayment
import io.creies.keel.loans.domain.NewLoan
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class LoansApi(private val http: Http) {
    suspend fun loans() = http.get(ListSerializer(Loan.serializer()), "/loans")

    suspend fun addLoan(d: NewLoan) = http.write(Loan.serializer(), "POST", "/loans", NewLoan.serializer(), d)

    suspend fun changeLoan(id: String, d: LoanEdit) = http.write(Loan.serializer(), "PUT", "/loans/$id", LoanEdit.serializer(), d)

    suspend fun deleteLoan(l: Loan) {
        http.send("DELETE", "/loans/${l.id}?version=${l.version}")
    }

    suspend fun payLoan(id: String, d: LoanPayment) = http.write(Loan.serializer(), "POST", "/loans/$id/payments", LoanPayment.serializer(), d)

    suspend fun forgetPayment(loan: String, transaction: String) = http.write(Loan.serializer(), "DELETE", "/loans/$loan/payments/$transaction")

    /** How much of a payment already recorded was interest. Zero takes it away. */
    suspend fun setInterest(loan: String, transaction: String, interest: Long, id: String) = http.write(
        Loan.serializer(), "PUT", "/loans/$loan/payments/$transaction/interest",
        buildJsonObject {
            put("interest", interest)
            put("interest_id", id)
        },
    )
}
