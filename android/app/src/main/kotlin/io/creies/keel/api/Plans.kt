@file:OptIn(ExperimentalSerializationApi::class)

package io.creies.keel.api

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

/** Goals, budgets and loans. As in `web/src/api/types`. */

// Goals.

@Serializable
enum class GoalKind(val label: String) {
    @SerialName("saving") Saving("Una meta"),
    @SerialName("emergency") Emergency("Emergencias"),
}

/** What a goal takes from an account. */
@Serializable
@JsonClassDiscriminator("by")
sealed interface Share {
    @Serializable
    @SerialName("amount")
    data class Fixed(val amount: Long) : Share

    @Serializable
    @SerialName("percent")
    data class Part(val percent: String) : Share
}

@Serializable
data class GoalShare(@SerialName("account_id") val accountId: String, val share: Share)

@Serializable
data class GoalPlace(
    @SerialName("account_id") val accountId: String,
    val share: Share,
    /** What it asks for, and what the account has for it. */
    val wanted: Long,
    val covered: Long,
)

@Serializable
data class GoalClosing(
    val date: String,
    /** What it had. */
    val amount: Long,
    /** What the purchase cost. */
    val spent: Long? = null,
)

@Serializable
data class Milestone(val months: Int? = null, val amount: Long, val reached: Boolean)

@Serializable
data class Goal(
    val id: String,
    val version: Long,
    val name: String,
    val kind: GoalKind,
    val currency: Currency,
    val target: Long,
    val months: Int? = null,
    val deadline: String? = null,
    val places: List<GoalPlace>,
    /** What its accounts really have for it. */
    val saved: Long,
    val missing: Long,
    /** What it asks its accounts for and they do not have. */
    val short: Long,
    /** To arrive on time. Only with a date. */
    val monthly: Long? = null,
    /** How long an emergency fund lasts with the expenses of late, in tenths of a month. */
    val covers: Long? = null,
    val closing: GoalClosing? = null,
    val milestones: List<Milestone> = emptyList(),
) {
    val isDone get() = missing == 0L
}

/** An account that can hold the money of goals. */
@Serializable
data class GoalAccount(
    @SerialName("account_id") val accountId: String,
    val name: String,
    val currency: Currency,
    /** Without a goal. */
    val free: Long,
)

@Serializable
data class GoalTotal(
    val currency: Currency,
    val assigned: Long,
    val free: Long,
    /** Average of the last complete months. Empty if there are none. */
    @SerialName("monthly_expenses") val monthlyExpenses: Long? = null,
)

@Serializable
data class GoalList(val goals: List<Goal>, val closed: List<Goal>, val accounts: List<GoalAccount>, val totals: List<GoalTotal>)

@Serializable
data class GoalData(
    val name: String, val kind: GoalKind, val target: Long, val months: Int?, val deadline: String?,
    /** Months for an emergency fund, cents otherwise. Null keeps the existing stages. */
    val milestones: List<Long>? = null,
)

/** What was bought with the money of a goal. */
@Serializable
@JsonClassDiscriminator("source")
sealed interface Purchase {
    @Serializable
    @SerialName("new")
    data class New(val transaction: TransactionInput) : Purchase

    @Serializable
    @SerialName("existing")
    data class Existing(@SerialName("transaction_id") val transactionId: String) : Purchase
}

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
