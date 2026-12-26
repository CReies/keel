package io.creies.keel.api

import java.io.File
import kotlinx.serialization.Serializable

/** What the list of transactions shows. Empty is everything. */
@Serializable
data class Filter(
    val text: String = "",
    val account: String? = null,
    /** Includes its subcategories. [NO_CATEGORY] finds those without one. */
    val category: String? = null,
    /** Only what is in the category itself, without its subcategories. */
    val direct: Boolean = false,
    val kind: TransactionKind? = null,
    val from: String? = null,
    val to: String? = null,
    val tag: String? = null,
    /** Whether it was already seen in the bank. */
    val verified: Boolean? = null,
) {
    /** Those chosen in the filters, without the text. */
    val active get() = listOfNotNull(account, category, kind, from, to, tag).size
    val isEmpty get() = active == 0 && text.isBlank()

    fun query(): List<Pair<String, String>> = listOf(
        "text" to text.trim().ifEmpty { null },
        "account_id" to account,
        "category_id" to category,
        "direct" to "true".takeIf { direct && category != null },
        "kind" to kind?.code,
        "from" to from,
        "to" to to,
        "tag" to tag,
        "verified" to verified?.toString(),
    ).mapNotNull { (k, v) -> v?.let { k to it } }

    companion object {
        const val NO_CATEGORY = "none"
    }
}

/** The part of Keel the outbox needs. */
interface TransactionsApi {
    suspend fun create(d: TransactionInput): Transaction
    suspend fun find(id: String): Transaction
    suspend fun replace(d: TransactionInput, version: Long): Transaction
    suspend fun delete(id: String, version: Long)
}

/** What the queue of files needs. Attaching the same one again does not repeat it. */
interface FilesApi {
    suspend fun attach(transaction: String, id: String, name: String, content: File): Transaction
    suspend fun detach(transaction: String, id: String): Transaction
}

/** What the outbox needs to answer the dates of the schedules. */
interface SchedulesApi {
    suspend fun schedule(id: String): ScheduleDetail
    suspend fun answer(id: String, date: String, r: Resolution): ScheduleDetail
    suspend fun reopen(id: String, date: String): ScheduleDetail
}
