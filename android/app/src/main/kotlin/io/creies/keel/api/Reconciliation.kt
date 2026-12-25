package io.creies.keel.api

import io.creies.keel.core.format.Currency
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the bank says against what Keel has. As in `web/src/api/types`. */

@Serializable
data class ChangedTransaction(val id: String, val date: String, val description: String, val deleted: Boolean)

@Serializable
data class Closing(
    val date: String,
    val balance: Long,
    /** How much the balance of that date has moved since then. */
    val change: Long,
    /** What was touched after closing. Only if the balance changed. */
    val changed: List<ChangedTransaction> = emptyList(),
)

@Serializable
enum class ExplanationReason {
    @SerialName("duplicate") Duplicate,
    @SerialName("pending") Pending,
    @SerialName("inverted_sign") InvertedSign,
    @SerialName("after_cutoff") AfterCutoff,
    @SerialName("missing_gmf") MissingGmf,
    @SerialName("missing_recurring") MissingRecurring,
}

@Serializable
data class Explanation(
    val reason: ExplanationReason,
    /** The transactions pointed at. In a duplicate, the last one is the extra. */
    val ids: List<String>,
    /** How much of the difference they account for. */
    val amount: Long,
    @SerialName("explains_all") val explainsAll: Boolean,
)

@Serializable
data class Reconciliation(
    @SerialName("keel_balance") val keelBalance: Long,
    /** Bank minus Keel. */
    val difference: Long? = null,
    val explanations: List<Explanation>,
    /** The transactions the explanations mention. */
    val transactions: List<Transaction>,
    /** The most recent ones first. */
    val closings: List<Closing>,
)

@Serializable
data class NewAccount(
    val id: String,
    val name: String,
    val kind: AccountKind,
    val currency: Currency,
    @SerialName("charges_gmf") val chargesGmf: Boolean,
    @SerialName("opening_balance") val openingBalance: Long,
    @SerialName("opening_date") val openingDate: String,
)

/** What a statement of a card says, typed by hand. */
@Serializable
data class StatementInput(
    val due: String,
    val minimum: Long,
    /** Negative if the balance is in favor. */
    val total: Long,
    val interest: Long,
    @SerialName("late_interest") val lateInterest: Long,
)
