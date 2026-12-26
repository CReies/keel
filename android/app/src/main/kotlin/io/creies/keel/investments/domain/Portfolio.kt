package io.creies.keel.investments.domain

import io.creies.keel.core.format.Currency
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class InvestmentAccount(
    val id: String,
    val name: String,
    val currency: Currency,
    val value: Long,
    /** What is not invested in anything. */
    val cash: Long,
    /** Since the beginning, with what was already sold or ended. */
    val gain: Long,
    val cdts: List<Cdt>,
    val assets: List<Asset>,
)

@Serializable
data class InvestmentTotal(val currency: Currency, val value: Long, val gain: Long)

@Serializable
data class Portfolio(
    val accounts: List<InvestmentAccount>,
    val totals: List<InvestmentTotal>,
    /** The ones in force today. */
    val rates: List<ExchangeRate>,
)

/** Where something is held: an investment account, or the name of a new one. */
@Serializable
data class Holder(@SerialName("account_id") val accountId: String, val name: String? = null, val currency: Currency? = null)

@Serializable
data class ExchangeRate(
    val currency: Currency,
    val date: String,
    /** Pesos for each unit. */
    val rate: String,
    /** The source did not answer the last time. */
    val stale: Boolean = false,
)

internal fun Portfolio.find(cdt: String): Pair<InvestmentAccount, Cdt>? =
    accounts.firstNotNullOfOrNull { a -> a.cdts.find { it.id == cdt }?.let { a to it } }
