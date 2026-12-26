package io.creies.keel.transactions.data

import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import java.io.File

/** What the queue of files needs. Attaching the same one again does not repeat it. */
interface FilesApi {
    suspend fun attach(transaction: String, id: String, name: String, content: File): Transaction
    suspend fun detach(transaction: String, id: String): Transaction
}

/** The part of Keel the outbox needs. */
interface TransactionsApi {
    suspend fun create(d: TransactionInput): Transaction
    suspend fun find(id: String): Transaction
    suspend fun replace(d: TransactionInput, version: Long): Transaction
    suspend fun delete(id: String, version: Long)
}
