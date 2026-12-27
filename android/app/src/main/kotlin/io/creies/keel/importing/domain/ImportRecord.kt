package io.creies.keel.importing.domain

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
)

@Serializable
data class Undone(val deleted: Int, /** Accounts and categories that are kept because something else already uses them. */ val kept: List<String>)
