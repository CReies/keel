package io.creies.keel.investments.domain

import io.creies.keel.core.format.capital
import io.creies.keel.core.format.daysBetween
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.symbol
import io.creies.keel.core.format.unit
import io.creies.keel.core.language.tr

/** The same rules as `web/src/investments/model.ts`. */

/** The last one known on a date, if it is close enough to be the one of a purchase. */
fun priceOn(prices: List<AssetPrice>, date: String): AssetPrice? = prices.find { it.date <= date && daysBetween(it.date, date) <= 7 }

/** `Dólar a $ 4.012,34` */
fun rateName(r: ExchangeRate) = 
    tr("{currency} a {price}", "currency" to r.currency.unit.capital(), "price" to "${mainCurrency().symbol}\u00a0${formatDecimal(r.rate)}")

fun nameOf(kind: OperationKind, asset: AssetKind): String = when (kind) {
    OperationKind.Buy -> if (asset == AssetKind.Fund) tr("Aporte") else tr("Compra")
    OperationKind.Sell -> if (asset == AssetKind.Fund) tr("Retiro") else tr("Venta")
    OperationKind.Dividend -> if (asset == AssetKind.Fund) tr("Rendimiento") else tr("Dividendo")
}

private val FORMAL = Regex("""^FONDO DE INVERSI[OÓ]N COLECTIVA( ABIERTO| CERRADO)?( CON PACTO DE PERMANENCIA)?( DENOMINADO)? """, RegexOption.IGNORE_CASE)

/** How the user knows the fund. */
fun tidy(fund: String): String = fund.replace(FORMAL, "")
