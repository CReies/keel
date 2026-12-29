package io.creies.keel.transactions.domain

import io.creies.keel.core.language.tr
import io.creies.keel.goals.domain.Purchase
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class TransactionKind(val code: String, val label: String) {
    @SerialName("expense") Expense("expense", tr("Gasto")),
    @SerialName("income") Income("income", tr("Ingreso")),
    @SerialName("transfer") Transfer("transfer", tr("Transferencia")),
    @SerialName("adjustment") Adjustment("adjustment", tr("Ajuste")),
    @SerialName("opening") Opening("opening", tr("Saldo inicial")),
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
    @SerialName("purchase") Purchase(tr("Una compra")),
    @SerialName("advance") Advance(tr("Un avance")),
    @SerialName("fee") Fee(tr("Cuota de manejo o cargo")),
    @SerialName("interest") Interest(tr("Intereses corrientes")),
    @SerialName("late_interest") LateInterest(tr("Intereses de mora")),
    @SerialName("payment") Payment(tr("Un pago")),
    @SerialName("refund") Refund(tr("Una devolución")),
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
data class BatchResult(val applied: Int, val skipped: Int)
