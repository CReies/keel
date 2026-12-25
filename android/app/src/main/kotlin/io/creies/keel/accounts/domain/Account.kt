package io.creies.keel.accounts.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.LoanDirection
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class NewAccount(
    val id: String,
    val name: String,
    val kind: AccountKind,
    val currency: Currency,
    @SerialName("charges_gmf") val chargesGmf: Boolean,
    @SerialName("opening_balance") val openingBalance: Long,
    @SerialName("opening_date") val openingDate: String,
)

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
