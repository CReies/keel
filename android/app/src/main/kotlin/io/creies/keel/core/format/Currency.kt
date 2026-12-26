package io.creies.keel.core.format

import kotlinx.serialization.Serializable

/** What the API sends and receives, as in `web/src/api/types`. Amounts are always in cents. */

@Serializable
enum class Currency(val symbol: String, val label: String) {
    COP("$", "Pesos"),
    USD("US$", "Dólares"),
    EUR("€", "Euros"),
}
