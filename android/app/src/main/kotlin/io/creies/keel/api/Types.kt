package io.creies.keel.api

import io.creies.keel.banker.Voice
import io.creies.keel.core.format.Currency
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.transactions.domain.FileView
import io.creies.keel.transactions.domain.TransactionInput
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Who is using Keel. */
@Serializable
data class Person(val id: String, val name: String, /** Invites the others. */ val admin: Boolean)

@Serializable
data class SessionStatus(
    val configured: Boolean,
    val active: Boolean,
    /** Servers before 0.12.5 have a single user, and do not say it. */
    val user: Person? = null,
    /** Servers before 0.11 do not say it. */
    val version: String? = null,
)

// The panel.

@Serializable
data class DateRange(val from: String, val to: String)

@Serializable
data class CategoryExpense(@SerialName("category_id") val categoryId: String? = null, val total: Long, val previous: Long)

@Serializable
data class DayExpense(val date: String, val total: Long)

@Serializable
data class CurrencySummary(
    val currency: Currency,
    val income: Long,
    val expenses: Long,
    @SerialName("previous_expenses") val previousExpenses: Long,
    val categories: List<CategoryExpense>,
    val days: List<DayExpense>,
    @SerialName("previous_days") val previousDays: List<DayExpense>,
)

/** Of a period still in progress, both sides reach the same day. */
@Serializable
data class Summary(val today: String, val period: DateRange, val previous: DateRange, val currencies: List<CurrencySummary>)

@Serializable
data class MonthTrend(val from: String, val to: String, val income: Long, val expenses: Long, val worth: Long)

/** Up to twelve months, from the first one with transactions. */
@Serializable
data class CurrencyTrend(val currency: Currency, val months: List<MonthTrend>)

// The assistant.

@Serializable
data class ConversationSummary(
    val id: String,
    val title: String,
    @SerialName("updated_at") val updatedAt: Long,
)

@Serializable
enum class ChatRole {
    @SerialName("user") User,
    @SerialName("assistant") Assistant,
}

@Serializable
enum class MessageStatus {
    @SerialName("pending") Pending,
    @SerialName("done") Done,
    @SerialName("failed") Failed,
}

@Serializable
enum class Attachment(val label: String) {
    @SerialName("photo") Photo("Foto"),
    @SerialName("voice") Voice("Nota de voz"),
}

@Serializable
enum class ProposalStatus(val label: String) {
    @SerialName("open") Open(""),
    @SerialName("confirmed") Confirmed("Guardado"),
    @SerialName("cancelled") Cancelled("Cancelado"),
    @SerialName("replaced") Replaced("Corregido más abajo"),
    @SerialName("expired") Expired("Venció sin confirmar"),
    @SerialName("undone") Undone("Eliminado"),
}

@Serializable
data class Similar(val date: String, val description: String, val waiting: Boolean)

@Serializable
data class Proposal(
    val id: String,
    val status: ProposalStatus,
    val data: TransactionInput,
    /** It changes a transaction that was already saved, instead of adding one. */
    @SerialName("changes_saved") val changesSaved: Boolean,
    val similar: List<Similar> = emptyList(),
    /** What will be attached when confirming it. */
    val files: List<FileView> = emptyList(),
)

@Serializable
data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val text: String,
    val attachment: Attachment? = null,
    val files: List<FileView> = emptyList(),
    val status: MessageStatus,
    val error: ErrorDetail? = null,
    val proposals: List<Proposal> = emptyList(),
)

@Serializable
data class Conversation(val id: String, val title: String, val messages: List<ChatMessage>) {
    val isAnswering get() = messages.any { it.status == MessageStatus.Pending }
}
