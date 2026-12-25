@file:OptIn(ExperimentalSerializationApi::class)

package io.creies.keel.api

import io.creies.keel.core.format.Currency
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

// Budgets.

@Serializable
data class BudgetLine(
    @SerialName("category_id") val categoryId: String,
    val limit: Long,
    /** With its subcategories. */
    val spent: Long,
    /** Part of the budget of its parent: it does not add to the total. */
    val inside: Boolean,
)

@Serializable
data class CurrencyBudget(
    val currency: Currency,
    val lines: List<BudgetLine>,
    val limit: Long,
    val spent: Long,
    /** Spent in categories without a budget. */
    val outside: Long,
)

@Serializable
data class AverageExpense(val currency: Currency, @SerialName("category_id") val categoryId: String? = null, val monthly: Long)

@Serializable
data class BudgetMonth(
    val period: DateRange,
    /** Days left in the month, with today. Zero if it already ended. */
    @SerialName("days_left") val daysLeft: Int,
    val currencies: List<CurrencyBudget>,
    /** What is spent in each category, to know where to start. */
    val averages: List<AverageExpense>,
)

@Serializable
data class BudgetInput(
    @SerialName("category_id") val categoryId: String,
    val currency: Currency,
    /** Any day of the month from which it applies. The earlier ones keep theirs. */
    val from: String,
    /** Empty: from then on there is no budget. */
    val amount: Long?,
)

// Loans.

@Serializable
enum class LoanMovementKind(val label: String) {
    @SerialName("disbursement") Disbursement("Préstamo"),
    @SerialName("payment") Payment("Abono"),
    @SerialName("interest") Interest("Intereses o cargos"),
    @SerialName("adjustment") Adjustment("Ajuste"),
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
)

@Serializable
data class LoanEdit(val version: Long, val name: String, val annual: String?, val due: String?, val archived: Boolean)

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
