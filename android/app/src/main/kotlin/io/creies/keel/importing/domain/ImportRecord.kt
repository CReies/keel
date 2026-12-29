package io.creies.keel.importing.domain

import io.creies.keel.core.format.listed
import io.creies.keel.core.format.pluralize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ImportRecord(
    val id: String,
    val file: String,
    @SerialName("created_at") val createdAt: Long,
    val undone: Boolean,
    /** Transactions it created that still exist. */
    val transactions: Int,
    /** The same, of the investments. */
    val operations: Int = 0,
) {
    /** «2 movimientos y 3 operaciones». Empty if it created nothing. */
    val created get() = listOfNotNull(
        if (transactions > 0) pluralize(transactions, "movimiento") else null, if (operations > 0) pluralize(operations, "operación", "operaciones") else null,
    ).listed()
}

@Serializable
data class Undone(val deleted: Int, /** Accounts and categories that are kept because something else already uses them. */ val kept: List<String>)
