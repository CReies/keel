package io.creies.keel.loans.data

import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.Store
import io.creies.keel.loans.domain.Loan
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer

/** The loans, also kept on the phone. */
class Loans(store: Store, api: LoansApi) {
    private val kept = Kept(store, "loans", ListSerializer(Loan.serializer()), api::loans)

    val all: StateFlow<List<Loan>?> = kept.value

    fun restore() = kept.restore()

    suspend fun refresh() {
        kept.refresh()
    }

    fun forget() = kept.forget()

    /** What Keel answered to a change. */
    fun saw(l: Loan) = kept.change { all -> if (all.any { it.id == l.id }) all.map { if (it.id == l.id) l else it } else all + l }

    fun forget(l: Loan) = kept.change { all -> all.filter { it.id != l.id } }
}
