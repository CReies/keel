package io.creies.keel.region.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.NumberStyle
import io.creies.keel.core.format.Region
import io.creies.keel.core.format.TransactionTax
import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.language.tr
import io.creies.keel.transactions.domain.parseRate
import java.math.BigDecimal
import kotlinx.serialization.Serializable

@Serializable
data class RegionForm(
    val country: String?, val currency: Currency, val zone: String, val numbers: NumberStyle,
    val taxed: Boolean = false, val taxName: String = "", val percent: String = "",
)

fun formOf(r: Region) = RegionForm(r.country, r.currency, r.zone, r.numbers, r.tax != null, r.tax?.name.orEmpty(), r.tax?.percent?.let(::localDecimals).orEmpty())

/** Choosing a country fills in the rest. Out of the list, what there was stays, without a tax of another place. */
fun RegionForm.of(country: String?, countries: List<CountryOption>): RegionForm =
    countries.find { it.region.country == country }?.let { formOf(it.region) } ?: copy(country = null, taxed = false)

class RegionReading(private val form: RegionForm) {
    private val percent = parseRate(form.percent)?.takeIf { BigDecimal(it) > BigDecimal.ZERO && BigDecimal(it) <= BigDecimal(100) }
    val nameError = tr("Escribe cómo se llama.").takeIf { form.taxed && form.taxName.isBlank() }
    val percentError = tr("Escribe un porcentaje, como {number}.", "number" to localDecimals("0.4")).takeIf { form.taxed && percent == null }
    val isReady = nameError == null && percentError == null

    fun region() = Region(form.country, form.currency, form.zone, form.numbers, if (form.taxed) TransactionTax(form.taxName.trim(), percent!!) else null)
}
