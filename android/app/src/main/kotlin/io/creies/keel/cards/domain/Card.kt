package io.creies.keel.cards.domain

import io.creies.keel.core.format.Currency
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class MissingRate {
    @SerialName("purchase") Purchase,
    @SerialName("late") Late,
}

@Serializable
data class CardStatus(
    val last4: String,
    @SerialName("credit_limit") val limit: Long,
    /** Never below zero. */
    val available: Long,
    /** What is left to pay of the last minimum, and until when. */
    @SerialName("minimum_pending") val minimumPending: Long,
    val due: String? = null,
    val overdue: Boolean,
    @SerialName("next_cutoff") val nextCutoff: String,
    @SerialName("missing_rates") val missingRates: List<MissingRate> = emptyList(),
)

/** The figures are empty until its terms are known. */
@Serializable
data class CardSummary(
    @SerialName("account_id") val accountId: String,
    val name: String,
    val currency: Currency,
    /** Negative if the balance is in favor. */
    val debt: Long,
    val status: CardStatus? = null,
)

/** What a cutoff charges. The items, less the credit, add up to the minimum. */
@Serializable
data class Breakdown(
    val single: Long,
    val installments: Long,
    val advances: Long,
    val interest: Long,
    @SerialName("late_interest") val lateInterest: Long,
    val fees: Long,
    val previous: Long,
    val credit: Long,
)

@Serializable
data class Bill(
    val cutoff: String,
    val due: String,
    val minimum: Long,
    /** The minimum plus the installments not billed yet, without future interest. */
    val total: Long,
    val breakdown: Breakdown,
    @SerialName("missing_rates") val missingRates: List<MissingRate> = emptyList(),
)

/** What the bank charged. It rules over what Keel calculates. */
@Serializable
data class RealStatement(
    val due: String,
    val minimum: Long,
    val total: Long,
    val alternative: Long? = null,
    val interest: Long,
    @SerialName("late_interest") val lateInterest: Long,
    val imported: Boolean,
    /** The statement before this one is missing, so the calculation starts from less. */
    @SerialName("follows_gap") val followsGap: Boolean,
)

@Serializable
data class CardCutoff(
    val bill: Bill,
    val real: RealStatement? = null,
    /** Interest and fees charged that no transaction records yet. */
    val unrecorded: Long,
)

@Serializable
data class LaterCutoff(val cutoff: String, val minimum: Long, val interest: Long)

@Serializable
data class PendingPurchase(
    @SerialName("transaction_id") val transactionId: String,
    val description: String,
    val date: String,
    val amount: Long,
    val installments: Int,
    @SerialName("installments_left") val installmentsLeft: Int,
    val installment: Long,
    /** Everything left to pay, billed or not. */
    val pending: Long,
    @SerialName("annual_rate") val annualRate: String? = null,
    @SerialName("with_interest") val withInterest: Boolean = annualRate != null,
    val interest: Long = 0,
    /** Already charged and still unpaid. */
    val billed: Long = 0,
    val ends: String? = null,
)

@Serializable
data class CardProgress(
    /** From the most recent to the oldest. */
    val closed: List<CardCutoff>,
    /** The one in progress, if the minimum is paid on time. */
    val next: Bill,
    val later: List<LaterCutoff>,
    val purchases: List<PendingPurchase>,
)

@Serializable
enum class DueRule {
    @SerialName("day_of_month") DayOfMonth,
    @SerialName("days_after") DaysAfter,
}

@Serializable
data class PaymentRule(val rule: DueRule, val value: Int)

/** The app only changes the days and the fee. The rest is sent back as it came. */
@Serializable
data class CardTerms(
    @SerialName("cutoff_day") val cutoffDay: Int,
    @SerialName("includes_cutoff_day") val includesCutoffDay: Boolean = true,
    val payment: PaymentRule,
    @SerialName("monthly_fee") val monthlyFee: Long = 0,
    @SerialName("interest_method") val interestMethod: String = "monthly",
    @SerialName("defers_first_interest") val defersFirstInterest: Boolean = false,
    @SerialName("charges_payment_day") val chargesPaymentDay: Boolean = false,
    val excess: String = "last_installments",
    @SerialName("truncates_installments") val truncatesInstallments: Boolean = false,
    @SerialName("alternative_percent") val alternativePercent: Int? = null,
)

/** A rate and the day it started to apply. */
@Serializable
data class DatedRate(val from: String, val annual: String)

@Serializable
data class CardRates(
    val purchase: List<DatedRate> = emptyList(),
    /** Without one, that of purchases. */
    val advance: List<DatedRate> = emptyList(),
    val late: List<DatedRate> = emptyList(),
)

/** What is read and what is sent have the same shape. The version is zero the first time. */
@Serializable
data class CardSettings(
    val version: Long,
    @SerialName("credit_limit") val limit: Long,
    val last4: String,
    val terms: CardTerms,
    val rates: CardRates,
)

@Serializable
data class CardView(val summary: CardSummary, val settings: CardSettings? = null, val detail: CardProgress? = null)

/** What a payment would achieve. Nothing is saved. */
@Serializable
data class Simulation(
    @SerialName("minimum_pending") val minimumPending: Long,
    /** Part of the minimum left unpaid. It becomes overdue. */
    val shortfall: Long,
    @SerialName("covers_alternative") val coversAlternative: Boolean,
    @SerialName("late_interest") val lateInterest: Long,
    val prepaid: Long,
    val credit: Long,
    @SerialName("debt_after") val debtAfter: Long,
    val next: Bill? = null,
    /** Until everything is paid, with this payment and with only the minimum. */
    @SerialName("future_interest") val futureInterest: Long,
    @SerialName("future_interest_with_minimum") val futureInterestWithMinimum: Long,
    @SerialName("cutoffs_left") val cutoffsLeft: Int,
    @SerialName("cutoffs_left_with_minimum") val cutoffsLeftWithMinimum: Int,
    @SerialName("missing_rates") val missingRates: List<MissingRate> = emptyList(),
)
