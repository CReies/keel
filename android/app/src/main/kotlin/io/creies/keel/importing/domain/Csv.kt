@file:OptIn(ExperimentalSerializationApi::class)

package io.creies.keel.importing.domain

import io.creies.keel.transactions.domain.Split
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

@Serializable
@JsonClassDiscriminator("layout")
sealed interface AmountColumns {
    @Serializable
    @SerialName("single")
    data class Single(val column: Int, val invert: Boolean) : AmountColumns

    @Serializable
    @SerialName("split")
    data class Split(val outflow: Int, val inflow: Int) : AmountColumns
}

@Serializable
enum class DateFormat(val label: String) {
    @SerialName("dmy") Dmy("Día, mes, año"),
    @SerialName("mdy") Mdy("Mes, día, año"),
    @SerialName("ymd") Ymd("Año, mes, día"),
}

@Serializable
enum class DecimalMark(val label: String) {
    @SerialName("comma") Comma("1.234,50"),
    @SerialName("dot") Dot("1,234.50"),
}

@Serializable
data class CsvOptions(
    val separator: String,
    /** How many rows come before the data, counting the headers. */
    val skip: Int,
    val date: Int,
    val description: Int?,
    val amount: AmountColumns,
    val balance: Int?,
    @SerialName("date_format") val dateFormat: DateFormat,
    val decimal: DecimalMark,
)

@Serializable
enum class IgnoreReason(val label: String) {
    @SerialName("date") Date("La fecha no se entiende."),
    @SerialName("amount") Amount("El monto no se entiende."),
    @SerialName("zero_amount") ZeroAmount("El monto es cero."),
}

@Serializable
data class IgnoredRow(val line: Int, val reason: IgnoreReason)

@Serializable
data class ParsedCsv(
    /** Empty where the file has none. */
    val headers: List<String>,
    val sample: List<List<String>>,
    val options: CsvOptions,
    val template: String? = null,
    val rows: List<StatementRow>,
    val ignored: List<IgnoredRow>,
    @SerialName("final_balance") val finalBalance: Long? = null,
)
