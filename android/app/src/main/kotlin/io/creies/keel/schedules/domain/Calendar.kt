package io.creies.keel.schedules.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.investments.domain.Cdt
import io.creies.keel.loans.domain.Loan
import io.creies.keel.transactions.domain.TransactionKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
