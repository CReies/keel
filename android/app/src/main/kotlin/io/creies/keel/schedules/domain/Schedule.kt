package io.creies.keel.schedules.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.transactions.domain.TransactionKind
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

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
