package io.creies.keel.settings.domain

import kotlinx.serialization.Serializable

const val RELEASES = "https://github.com/CReies/keel/releases/latest"
const val SOURCE = "https://github.com/CReies/keel"
const val SPONSORS = "https://github.com/sponsors/CReies"

/** The settings, by what they are about. The same ones as the web, and those of the phone. */
@Serializable
enum class SettingsPart(val label: String) {
    Account("Mi cuenta"), Look("Apariencia"), Money("Finanzas"), Banker("Banker"), Alerts("Avisos y seguridad"), Data("Datos"),

    /** Only for the administrator. */
    Plugins("Plugins"),
    System("Sistema")
}
