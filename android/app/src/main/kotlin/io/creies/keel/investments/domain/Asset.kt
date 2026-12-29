package io.creies.keel.investments.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.core.language.tr
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class AssetKind(val label: String) {
    @SerialName("fund") Fund(tr("Fondo")),
    @SerialName("stock") Stock(tr("Acción")),
}

@Serializable
enum class PriceSource(val label: String) {
    @SerialName("manual") Manual(tr("escrito a mano")),
    @SerialName("official") Official(tr("publicado")),
    @SerialName("operation") Operation(tr("de tu última operación")),
}

@Serializable
data class AssetPrice(val date: String, val price: String, val source: PriceSource)

/** A gain in the main currency, split between what the asset did and what the currency did. */
@Serializable
data class LocalGain(val asset: Long, val currency: Long)

/** Which plugin knows its price, and by which code. */
@Serializable
data class AssetQuote(val plugin: String, val code: String)

/** What is said of an asset when saving it. Its price comes from a single place: a fund, a plugin or by hand. */
data class AssetInput(val name: String, val kind: AssetKind, val fund: String?, val quote: AssetQuote?)

@Serializable
data class Asset(
    val id: String,
    @SerialName("account_id") val accountId: String,
    val name: String,
    val kind: AssetKind,
    val currency: Currency,
    /** If its price arrives by itself. */
    @SerialName("fund_code") val fundCode: String? = null,
    val quote: AssetQuote? = null,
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
    /** The same gain in the main currency. Only for another currency, if all its rates are known. */
    val local: LocalGain? = null,
) {
    /** Its price arrives by itself. */
    val isFollowed get() = fundCode != null || quote != null
    val isHeld get() = units != "0"
}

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
