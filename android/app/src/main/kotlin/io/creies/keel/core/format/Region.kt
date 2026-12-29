package io.creies.keel.core.format

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.creies.keel.core.language.tr
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What groups the thousands and what comes before the decimals, with a sample. */
@Serializable
enum class NumberStyle(internal val thousands: Char, internal val decimal: Char, val sample: String) {
    @SerialName("comma") Comma('.', ',', "1.234,56"),
    @SerialName("point") Point(',', '.', "1,234.56"),
    @SerialName("space") Space('\u00a0', ',', "1\u00a0234,56"),
}

/** What the banks charge on each transaction, as each person calls it. */
@Serializable
data class TransactionTax(val name: String, val percent: String)

/** Where someone keeps their accounts, and what depends on it. */
@Serializable
data class Region(
    /** Out of the list, `null`. */
    val country: String?,
    /** The totals are added up in it. */
    val currency: Currency,
    val zone: String,
    val numbers: NumberStyle,
    val tax: TransactionTax? = null,
)

@Serializable
data class RegionView(
    /** Whether the person has said it. */
    val chosen: Boolean,
    val region: Region,
    @SerialName("tax_currency") val taxCurrency: Currency,
)

/** Where everyone was before there was a choice. */
val COLOMBIA = RegionView(false, Region("CO", Currency.COP, "America/Bogota", NumberStyle.Comma, TransactionTax("4x1000", "0.4")), Currency.COP)

/** The one of who is in. All that writes amounts and dates reads it, and what is on screen is painted again when it changes. */
var here: RegionView by mutableStateOf(COLOMBIA)

fun mainCurrency(): Currency = here.region.currency

fun taxName(): String = here.region.tax?.name ?: tr("impuesto")

fun isTaxed(currency: Currency?): Boolean = here.region.tax != null && currency == here.taxCurrency
