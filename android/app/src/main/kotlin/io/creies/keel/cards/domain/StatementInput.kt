package io.creies.keel.cards.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a statement of a card says, typed by hand. */
@Serializable
data class StatementInput(
    val due: String,
    val minimum: Long,
    /** Negative if the balance is in favor. */
    val total: Long,
    val interest: Long,
    @SerialName("late_interest") val lateInterest: Long,
)
