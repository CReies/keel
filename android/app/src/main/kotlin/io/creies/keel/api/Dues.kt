package io.creies.keel.api

import io.creies.keel.core.format.Currency
import io.creies.keel.goals.domain.Purchase
import io.creies.keel.investments.domain.Cdt
import io.creies.keel.loans.domain.Loan
import io.creies.keel.transactions.domain.TransactionKind
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

/** Cards, schedules and the calendar: what has to be paid and when. As in `web/src/api/types`. */

// Cards.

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

// Schedules.

@Serializable
enum class FrequencyUnit(val label: String) {
    @SerialName("month") Month("Cada mes"),
    @SerialName("half_month") HalfMonth("Dos veces al mes"),
    @SerialName("week") Week("Cada semana"),
    @SerialName("year") Year("Cada año"),
    @SerialName("day") Day("Cada cierto número de días"),
    @SerialName("once") Once("Una sola vez"),
}

@Serializable
data class Recurrence(
    val start: String,
    val unit: FrequencyUnit,
    val every: Int = 1,
    /** The last day of the month, even if `start` falls on a shorter one. */
    @SerialName("month_end") val monthEnd: Boolean = false,
    val until: String? = null,
)

@Serializable
enum class ScheduleStatus(val code: String, val label: String) {
    @SerialName("active") Active("active", "Activo"),
    @SerialName("paused") Paused("paused", "En pausa"),
    @SerialName("cancelled") Cancelled("cancelled", "Cancelado"),
}

@Serializable
data class NextOccurrence(val date: String, val amount: Long)

/** A transaction that seems to be the one of a date. */
@Serializable
data class Candidate(@SerialName("transaction_id") val transactionId: String, val date: String, val amount: Long, val description: String)

/** Why an automatic one was not recorded on its own. */
@Serializable
enum class Issue(val text: String) {
    @SerialName("account_archived") AccountArchived("No se registró: la cuenta está archivada."),
    @SerialName("closed_period") ClosedPeriod("No se registró solo: la cuenta ya está cuadrada hasta una fecha posterior."),
    @SerialName("possible_duplicate") PossibleDuplicate("No se registró solo: hay un movimiento parecido."),
}

@Serializable
data class PendingOccurrence(val date: String, val amount: Long, val issue: Issue? = null, val candidate: Candidate? = null)

@Serializable
data class PriceIncrease(val from: String, val previous: Long, val amount: Long)

/** The bank charged something other than what Keel recorded. */
@Serializable
data class Mismatch(val date: String, val recorded: Long, val charged: Candidate)

@Serializable
data class Schedule(
    val id: String,
    val version: Long,
    val name: String,
    val kind: TransactionKind,
    @SerialName("account_id") val accountId: String,
    @SerialName("to_account_id") val toAccountId: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("charges_gmf") val chargesGmf: Boolean,
    val subscription: Boolean,
    val automatic: Boolean,
    val recurrence: Recurrence,
    val status: ScheduleStatus,
    @SerialName("stopped_from") val stoppedFrom: String? = null,
    val currency: Currency,
    /** Charged to a credit card: it is paid later, with the card. */
    @SerialName("on_card") val onCard: Boolean,
    /** The price of the next date or, if there is none, the last one. */
    val amount: Long,
    /** Dates that arrived and wait for an answer. */
    val pending: List<PendingOccurrence>,
    val next: NextOccurrence? = null,
    /** Active, but with no dates left. */
    val finished: Boolean,
    val increase: PriceIncrease? = null,
    val mismatch: Mismatch? = null,
) {
    val isLive get() = status == ScheduleStatus.Active && !finished
}

@Serializable
enum class ScheduleGroup {
    @SerialName("subscriptions") Subscriptions,
    @SerialName("payments") Payments,
    @SerialName("income") Income,
}

/** What the active ones add up to, spread over the year. */
@Serializable
data class ScheduleTotal(val group: ScheduleGroup, val currency: Currency, val count: Int, val monthly: Long, val yearly: Long)

@Serializable
data class ScheduleList(val schedules: List<Schedule>, val totals: List<ScheduleTotal>)

@Serializable
data class Price(val from: String, val amount: Long)

@Serializable
enum class OccurrenceStatus(val label: String) {
    @SerialName("recorded") Recorded("Registrado"),
    @SerialName("linked") Linked("Enlazado a un movimiento"),
    @SerialName("skipped") Skipped("Omitido"),
    @SerialName("paused") Paused("En pausa"),
    @SerialName("deleted") Deleted("Movimiento eliminado"),
}

@Serializable
data class PastOccurrence(
    val date: String,
    val status: OccurrenceStatus,
    @SerialName("transaction_id") val transactionId: String? = null,
    /** What the transaction says today. */
    val amount: Long? = null,
)

/** Prices and history go from the most recent to the oldest. */
@Serializable
data class ScheduleDetail(val schedule: Schedule, val prices: List<Price>, val history: List<PastOccurrence>)

@Serializable
data class ScheduleData(
    val name: String,
    val kind: TransactionKind,
    @SerialName("account_id") val accountId: String,
    @SerialName("to_account_id") val toAccountId: String?,
    @SerialName("category_id") val categoryId: String?,
    @SerialName("charges_gmf") val chargesGmf: Boolean,
    val subscription: Boolean,
    val automatic: Boolean,
    val recurrence: Recurrence,
)

/** What is answered about a date. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("action")
sealed interface Resolution {
    /** With another amount it can become the price from here on. */
    @Serializable
    @SerialName("record")
    data class Record(val date: String, val amount: Long, @SerialName("update_price") val updatePrice: Boolean) : Resolution

    /** It is a transaction that already exists. */
    @Serializable
    @SerialName("link")
    data class Link(@SerialName("transaction_id") val transactionId: String, @SerialName("update_price") val updatePrice: Boolean) : Resolution

    @Serializable
    @SerialName("skip")
    data object Skip : Resolution
}

// The calendar.

@Serializable
enum class CalendarSource {
    @SerialName("schedule") Schedule,
    @SerialName("card") Card,
    @SerialName("cdt") Cdt,
    @SerialName("loan") Loan,
}

/** What it does to the money of the user. */
@Serializable
enum class CalendarFlow {
    @SerialName("pay") Pay,
    @SerialName("receive") Receive,
    @SerialName("move") Move,
}

@Serializable
enum class CalendarStatus {
    @SerialName("recorded") Recorded,
    @SerialName("due") Due,
    @SerialName("upcoming") Upcoming,
}

@Serializable
data class CalendarItem(
    val date: String,
    val source: CalendarSource,
    /** Of the schedule or of the account of the card. */
    val id: String,
    val name: String,
    val kind: TransactionKind,
    val flow: CalendarFlow,
    val amount: Long,
    val currency: Currency,
    val status: CalendarStatus,
    @SerialName("on_card") val onCard: Boolean,
    /** The minimum of a cutoff that has not arrived. */
    val estimated: Boolean,
)

@Serializable
data class CalendarTotal(val currency: Currency, @SerialName("to_pay") val toPay: Long, @SerialName("to_receive") val toReceive: Long)

@Serializable
data class Calendar(
    /** Unresolved from before the first day. */
    val overdue: List<CalendarItem>,
    val items: List<CalendarItem>,
    val totals: List<CalendarTotal>,
)
