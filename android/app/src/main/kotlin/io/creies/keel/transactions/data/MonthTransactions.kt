package io.creies.keel.transactions.data

import io.creies.keel.core.database.KeptEach
import io.creies.keel.core.database.Store
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.today
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Transaction
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer

/** Every transaction of the months that are looked at, by their first day. The current one stays on the phone. */
class MonthTransactions(store: Store, api: TransactionsClient) {
    private val kept = KeptEach(store, "between", ListSerializer(Transaction.serializer()), { it == monthOffset(today(), 0) }) { allOf(api, it) }
    val months: StateFlow<Map<String, List<Transaction>>> = kept.value

    /** Before refreshing, so what was kept is not written over. */
    fun restore() = kept.restore()
    suspend fun refresh(month: String) = kept.refresh(month)
    fun forget() = kept.forget()
}

/** All of them: the list comes in pages. */
private suspend fun allOf(api: TransactionsClient, month: String): List<Transaction> {
    val filter = Filter(from = month, to = addDays(monthOffset(month, 1), -1))
    val list = ArrayList<Transaction>()
    var before: String? = null
    do {
        val page = api.transactions(filter, before, 200)
        list += page.transactions
        before = page.next
    } while (before != null)
    return list
}
