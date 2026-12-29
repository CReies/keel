@file:OptIn(ExperimentalSerializationApi::class)

package io.creies.keel.goals.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.core.language.tr
import io.creies.keel.transactions.domain.TransactionInput
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

@Serializable
enum class GoalKind(val label: String) {
    @SerialName("saving") Saving(tr("Una meta")),
    @SerialName("emergency") Emergency(tr("Emergencias")),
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
