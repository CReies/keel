package io.creies.keel.api

import io.creies.keel.core.format.Currency
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What is invested. As in `web/src/api/types`. Units, prices and rates travel as exact text. */

@Serializable
enum class Payout(val label: String) {
    @SerialName("maturity") Maturity("Al vencimiento"),
    @SerialName("monthly") Monthly("Cada mes"),
    @SerialName("quarterly") Quarterly("Cada tres meses"),
    @SerialName("semiannual") Semiannual("Cada seis meses"),
    @SerialName("annual") Annual("Cada año"),
}

@Serializable
data class CdtTerms(
    val principal: Long,
    /** Effective annual, in percent. */
    val annual: String,
    val opened: String,
    val maturity: String,
    /** How the bank counts the days of the year: `360` or `365`. */
    @SerialName("day_count") val dayCount: String,
    val payout: Payout,
    /** Percent of the interest the bank keeps for the tax office. */
    val withholding: String,
)

@Serializable
enum class CdtStatus {
    @SerialName("active") Active,
    @SerialName("matured") Matured,
    @SerialName("closed") Closed,
}

@Serializable
data class CdtInterest(val gross: Long, val net: Long)

@Serializable
data class InterestPayment(val date: String, val interest: CdtInterest)

@Serializable
data class ReceivedInterest(val date: String, @SerialName("received_on") val receivedOn: String, val amount: Long)

@Serializable
data class CdtClosing(
    val date: String,
    /** Capital and net interest. */
    val amount: Long,
    @SerialName("renewed_into") val renewedInto: String? = null,
)

@Serializable
data class Cdt(
    val id: String,
    @SerialName("account_id") val accountId: String,
    val name: String,
    val terms: CdtTerms,
    val version: Long,
    val status: CdtStatus,
    /** Today, after the withholding: the capital and the interest not received yet. */
    val value: Long,
    /** Up to today. Once closed, what was really received. */
    val earned: CdtInterest,
    /** What arrives on the maturity: the capital and the last interest. */
    @SerialName("at_maturity") val atMaturity: Long,
    /** Interest whose day arrived and is not recorded. */
    val pending: List<InterestPayment>,
    /** Before the maturity. */
    val next: InterestPayment? = null,
    val received: List<ReceivedInterest>,
    val closing: CdtClosing? = null,
    @SerialName("renewed_from") val renewedFrom: String? = null,
)

@Serializable
enum class AssetKind(val label: String) {
    @SerialName("fund") Fund("Fondo"),
    @SerialName("stock") Stock("Acción"),
}

@Serializable
enum class PriceSource(val label: String) {
    @SerialName("manual") Manual("escrito a mano"),
    @SerialName("official") Official("publicado"),
    @SerialName("operation") Operation("de tu última operación"),
}

@Serializable
data class AssetPrice(val date: String, val price: String, val source: PriceSource)

/** A gain in pesos, split between what the asset did and what the currency did. */
@Serializable
data class LocalGain(val asset: Long, val currency: Long)

@Serializable
data class Asset(
    val id: String,
    @SerialName("account_id") val accountId: String,
    val name: String,
    val kind: AssetKind,
    val currency: Currency,
    /** If its price arrives by itself. */
    @SerialName("fund_code") val fundCode: String? = null,
    val version: Long,
    val units: String,
    /** The last one known. Without one it is worth what it cost. */
    val price: AssetPrice? = null,
    /** The source did not answer the last time. */
    val stale: Boolean,
    val value: Long,
    /** Of what is still held, with its commissions. */
    val cost: Long,
    val unrealized: Long,
    /** From what was sold. */
    val realized: Long,
    val dividends: Long,
    val gain: Long,
    /** The same gain in pesos. Only for another currency, if all its rates are known. */
    val local: LocalGain? = null,
) {
    val isHeld get() = units != "0"
}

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

@Serializable
enum class OperationKind {
    @SerialName("buy") Buy,
    @SerialName("sell") Sell,
    @SerialName("dividend") Dividend,
}

/** What is read and what is sent have the same shape. The version is zero for a new one. */
@Serializable
data class Operation(
    val id: String,
    val version: Long,
    val date: String,
    val kind: OperationKind,
    /** Zero for a dividend. */
    val units: String,
    /** Before the commission. */
    val amount: Long,
    val fee: Long,
    /** Pesos for each unit of the currency. Empty takes the one in force that day. */
    val fx: String? = null,
)

@Serializable
data class AssetDetail(
    val asset: Asset,
    val operations: List<Operation>,
    /** The most recent ones first. */
    val prices: List<AssetPrice>,
)

/** A participation of a fund, with the value of its unit. */
@Serializable
data class Fund(val code: String, val name: String, val entity: String, val participation: String, val price: String, val date: String)

/** Where something is held: an investment account, or the name of a new one. */
@Serializable
data class Holder(@SerialName("account_id") val accountId: String, val name: String? = null, val currency: Currency? = null)

/** The account the capital leaves from. */
@Serializable
data class Funding(@SerialName("transaction_id") val transactionId: String, @SerialName("account_id") val accountId: String, @SerialName("charges_gmf") val chargesGmf: Boolean)

/** Money a CDT pays. */
@Serializable
data class CdtReceipt(
    val date: String,
    val amount: Long,
    @SerialName("transaction_id") val transactionId: String,
    /** Empty if it stays in the investment account. */
    @SerialName("to_account_id") val toAccountId: String?,
)
