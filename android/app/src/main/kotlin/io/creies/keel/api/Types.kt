package io.creies.keel.api

import io.creies.keel.banker.Voice
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the API sends and receives, as in `web/src/api/types`. Amounts are always in cents. */

@Serializable
enum class Currency(val symbol: String, val label: String) {
    COP("$", "Pesos"),
    USD("US$", "Dólares"),
    EUR("€", "Euros"),
}

@Serializable
enum class AccountKind(val label: String) {
    @SerialName("bank") Bank("Cuenta de banco"),
    @SerialName("wallet") Wallet("Billetera"),
    @SerialName("cash") Cash("Efectivo"),
    @SerialName("platform") Platform("Plataforma"),
    @SerialName("card") Card("Tarjeta de crédito"),
    @SerialName("investment") Investment("Inversión"),
    @SerialName("loan") Loan("Préstamo"),
}

@Serializable
enum class LoanDirection {
    @SerialName("lent") Lent,
    @SerialName("borrowed") Borrowed,
}

@Serializable
data class Account(
    val id: String,
    val name: String,
    val kind: AccountKind,
    val loan: LoanDirection? = null,
    val currency: Currency,
    @SerialName("charges_gmf") val chargesGmf: Boolean,
    val archived: Boolean,
    val balance: Long,
    /** What it is worth today. It only differs from the balance in an investment. */
    val value: Long,
    @SerialName("closed_until") val closedUntil: String? = null,
    /** How much the balance moved as of the last closing date. */
    @SerialName("closed_change") val closedChange: Long = 0,
    /** Zero in what was kept before it was needed here. */
    val version: Long = 0,
)

@Serializable
enum class CategoryKind {
    @SerialName("income") Income,
    @SerialName("expense") Expense,
}

@Serializable
data class Category(
    val id: String,
    val name: String,
    val kind: CategoryKind,
    @SerialName("parent_id") val parentId: String? = null,
    val archived: Boolean,
    val system: Boolean,
)

@Serializable
enum class TransactionKind(val code: String, val label: String) {
    @SerialName("expense") Expense("expense", "Gasto"),
    @SerialName("income") Income("income", "Ingreso"),
    @SerialName("transfer") Transfer("transfer", "Transferencia"),
    @SerialName("adjustment") Adjustment("adjustment", "Ajuste"),
    @SerialName("opening") Opening("opening", "Saldo inicial"),
    ;

    val hasCategory get() = this == Expense || this == Income

    /** They carry the sign with which they affect the account. */
    val isSigned get() = this == Adjustment || this == Opening
}

@Serializable
enum class EntryRole {
    @SerialName("main") Main,
    @SerialName("gmf") Gmf,
}

@Serializable
data class Entry(
    @SerialName("account_id") val accountId: String,
    val amount: Long,
    val role: EntryRole = EntryRole.Main,
    @SerialName("category_id") val categoryId: String? = null,
    /** Only if it differs from the transaction's. */
    val date: String? = null,
    val verified: Boolean = false,
)

@Serializable
enum class CardNature(val label: String) {
    @SerialName("purchase") Purchase("Una compra"),
    @SerialName("advance") Advance("Un avance"),
    @SerialName("fee") Fee("Cuota de manejo o cargo"),
    @SerialName("interest") Interest("Intereses corrientes"),
    @SerialName("late_interest") LateInterest("Intereses de mora"),
    @SerialName("payment") Payment("Un pago"),
    @SerialName("refund") Refund("Una devolución"),
}

@Serializable
data class CardDetail(
    val nature: CardNature,
    val installments: Int,
    @SerialName("with_interest") val withInterest: Boolean,
    /** Effective annual. Without it, that of the card on the day of the purchase. */
    @SerialName("annual_rate") val annualRate: String? = null,
    /** The purchase a payment or refund goes to. */
    @SerialName("target_id") val targetId: String? = null,
)

/** A photo or a document that Keel keeps. */
@Serializable
data class FileView(val id: String, val name: String, val mime: String, val size: Long)

@Serializable
data class Transaction(
    val id: String,
    val date: String,
    val kind: TransactionKind,
    val description: String,
    val note: String,
    val tags: List<String>,
    /** Zero: it is only on this device. */
    val version: Long,
    val assistant: Boolean = false,
    val entries: List<Entry>,
    val card: CardDetail? = null,
    val files: List<FileView> = emptyList(),
)

@Serializable
data class Split(@SerialName("category_id") val categoryId: String?, val amount: Long)

/** Every field is always sent, also when it is empty. */
@Serializable
data class TransactionInput(
    val id: String,
    val date: String,
    val kind: TransactionKind,
    @SerialName("account_id") val accountId: String,
    @SerialName("to_account_id") val toAccountId: String? = null,
    /** A negative expense or income is a refund. */
    val amount: Long,
    @SerialName("to_amount") val toAmount: Long? = null,
    @SerialName("category_id") val categoryId: String? = null,
    val description: String = "",
    val note: String = "",
    val tags: List<String> = emptyList(),
    @SerialName("charges_gmf") val chargesGmf: Boolean = false,
    val splits: List<Split> = emptyList(),
    /** When the money of a transfer arrived on another day. */
    @SerialName("to_date") val toDate: String? = null,
    val card: CardDetail? = null,
)

@Serializable
data class TransactionPage(val transactions: List<Transaction>, val next: String? = null)

@Serializable
data class UsedDescription(
    val description: String,
    val kind: TransactionKind,
    @SerialName("account_id") val accountId: String,
    @SerialName("category_id") val categoryId: String? = null,
)

@Serializable
data class Suggestions(
    @SerialName("account_id") val accountId: String? = null,
    /** The most used in the last 90 days, in descending order. */
    val categories: List<String> = emptyList(),
    val descriptions: List<UsedDescription> = emptyList(),
    val tags: List<String> = emptyList(),
)

@Serializable
data class ExchangeRate(
    val currency: Currency,
    val date: String,
    /** Pesos for each unit. */
    val rate: String,
    /** The source did not answer the last time. */
    val stale: Boolean = false,
)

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

@Serializable
data class BatchResult(val applied: Int, val skipped: Int)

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
