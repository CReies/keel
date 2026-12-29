@file:OptIn(ExperimentalSerializationApi::class)

package io.creies.keel.loans.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.core.language.tr
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

@Serializable
enum class LoanMovementKind(val label: String) {
    @SerialName("disbursement") Disbursement(tr("Préstamo")),
    @SerialName("payment") Payment(tr("Abono")),
    @SerialName("interest") Interest(tr("Intereses o cargos")),
    @SerialName("adjustment") Adjustment(tr("Ajuste")),
}

@Serializable
data class LoanMovement(
    @SerialName("transaction_id") val transactionId: String,
    val date: String,
    val kind: LoanMovementKind,
    /** Positive, except for an adjustment that lowers what is owed. */
    val amount: Long,
    /** The part of a payment that is interest. */
    val interest: Long,
    /** Where the money went to or came from. */
    @SerialName("account_id") val accountId: String? = null,
)

@Serializable
data class Loan(
    val id: String,
    val version: Long,
    val name: String,
    val direction: LoanDirection,
    val currency: Currency,
    val archived: Boolean,
    val annual: String? = null,
    val due: String? = null,
    /** What is left. Negative if more was paid. */
    val owed: Long,
    /** Payments without their interest. */
    val repaid: Long,
    val interest: Long,
    /** What the interest since the last payment would be. Only with a rate. */
    @SerialName("suggested_interest") val suggestedInterest: Long? = null,
    /** From the most recent to the oldest. */
    val movements: List<LoanMovement>,
    /** Only what was recorded when it was created: it can be deleted. */
    val untouched: Boolean,
    val installment: Long? = null,
    @SerialName("installment_guessed") val installmentGuessed: Boolean = false,
    @SerialName("installments_left") val installmentsLeft: Int? = null,
) {
    /** Everything that was owed at some point, to know how much of it is paid. */
    val total get() = maxOf(0, owed) + repaid
}

/** Which movement of the bank it is. */
@Serializable
@JsonClassDiscriminator("source")
sealed interface LoanMoney {
    @Serializable
    @SerialName("new")
    data class New(
        /** Repeating the request does not move the money twice. */
        @SerialName("transaction_id") val transactionId: String,
        @SerialName("account_id") val accountId: String,
        @SerialName("charges_gmf") val chargesGmf: Boolean,
        /** There is another one alike and it is not the same. */
        val repeated: Boolean,
    ) : LoanMoney

    @Serializable
    @SerialName("existing")
    data class Existing(@SerialName("transaction_id") val transactionId: String) : LoanMoney
}

@Serializable
data class NewLoan(
    val id: String,
    val name: String,
    val direction: LoanDirection,
    val currency: Currency,
    /** What is owed on that date. With an existing movement, they are those of the movement. */
    val amount: Long,
    val date: String,
    val annual: String?,
    val due: String?,
    /** Empty if the money moved before what Keel knows. */
    val money: LoanMoney?,
    val installment: Long? = null,
)

@Serializable
data class LoanEdit(
    val version: Long, val name: String, val annual: String?, val due: String?, val archived: Boolean,
    /** Zero clears the written installment. Null keeps it. */
    val installment: Long? = null,
)

@Serializable
data class LoanPayment(
    val money: LoanMoney,
    /** Everything that was paid. */
    val amount: Long,
    val date: String,
    /** The part that is interest, and the identifier of its transaction. */
    val interest: Long,
    @SerialName("interest_id") val interestId: String,
)

@Serializable
enum class LoanDirection {
    @SerialName("lent") Lent,
    @SerialName("borrowed") Borrowed,
}
