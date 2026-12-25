package io.creies.keel.transactions.data

import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput

/** The part of Keel the outbox needs. */
interface TransactionsApi {
    suspend fun create(d: TransactionInput): Transaction
    suspend fun find(id: String): Transaction
    suspend fun replace(d: TransactionInput, version: Long): Transaction
    suspend fun delete(id: String, version: Long)
}
