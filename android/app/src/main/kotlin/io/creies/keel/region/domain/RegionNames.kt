package io.creies.keel.region.domain

import io.creies.keel.core.format.Region
import io.creies.keel.core.format.capital
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.official
import io.creies.keel.core.language.Language
import io.creies.keel.core.language.language
import io.creies.keel.core.language.tr
import java.time.ZoneId
import java.util.Locale

fun countryName(code: String?): String = if (code == null) tr("Otro país") else Locale.Builder().setRegion(code).build().getDisplayCountry(language.locale)

/** The zones are named after a city in English and without accents: these are the ones that change in Spanish. The same ones as the web. */
private val CITIES = mapOf(
    "America/Argentina/Cordoba" to "Córdoba",
    "America/Argentina/Tucuman" to "Tucumán",
    "America/Asuncion" to "Asunción",
    "America/Bogota" to "Bogotá",
    "America/Cancun" to "Cancún",
    "America/Ciudad_Juarez" to "Ciudad Juárez",
    "America/Havana" to "La Habana",
    "America/Los_Angeles" to "Los Ángeles",
    "America/Mazatlan" to "Mazatlán",
    "America/Merida" to "Mérida",
    "America/Mexico_City" to "Ciudad de México",
    "America/New_York" to "Nueva York",
    "America/Panama" to "Panamá",
    "Atlantic/Canary" to "Canarias",
    "Pacific/Easter" to "Isla de Pascua",
    "Pacific/Galapagos" to "Galápagos",
)

fun zoneName(zone: String): String {
    if (zone == "Etc/UTC") return tr("Hora universal (UTC)")
    return CITIES[zone]?.takeIf { language == Language.Es } ?: zone.substringAfterLast('/').replace('_', ' ')
}

/** Those of a city, and the universal one. */
fun allZones(): List<String> = ZoneId.getAvailableZoneIds().filter { '/' in it && !it.startsWith("Etc/") && !it.startsWith("SystemV/") } + "Etc/UTC"

/** `Chile, pesos chilenos` or `Colombia, pesos`. */
fun summaryOf(r: Region): String = "${countryName(r.country)}, ${r.currency.inWords}"

/** In full, for who has not chosen yet. */
fun proposalText(r: Region): String {
    val place = if (r.country == null) r.currency.official.capital() else "${countryName(r.country)}, ${r.currency.official}"
    return tr("{proposalText}, con la hora de {zoneName}.", "proposalText" to place, "zoneName" to zoneName(r.zone))
}
