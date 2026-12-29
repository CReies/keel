package io.creies.keel.settings.domain

import io.creies.keel.core.language.tr
import kotlinx.serialization.Serializable

const val RELEASES = "https://github.com/CReies/keel/releases/latest"
const val SOURCE = "https://github.com/CReies/keel"
const val SPONSORS = "https://github.com/sponsors/CReies"

/** The settings, by what they are about. The same ones as the web, and those of the phone. */
@Serializable
enum class SettingsPart(val label: String) {
    Account(tr("Mi cuenta")), Look(tr("Apariencia")), Money(tr("Finanzas")), Banker(tr("Banker")), Alerts(tr("Avisos y seguridad")), Data(tr("Datos")),

    /** Only for the administrator. */
    Plugins(tr("Plugins")),
    System(tr("Sistema"))
}
