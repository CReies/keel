package io.creies.keel.core.language

import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Those Keel speaks, each one as it calls itself. A new one also needs its folder in `languages`, at the root of the project. */
@Serializable
enum class Language(val code: String, val label: String) {
    @SerialName("es") Es("es", "Español"),
    @SerialName("en") En("en", "English"),
    @SerialName("fr") Fr("fr", "Français"),
    @SerialName("de") De("de", "Deutsch"),
    @SerialName("ru") Ru("ru", "Русский"),
    ;

    /** The Spanish of Keel is the one of Colombia. */
    val locale: Locale by lazy { Locale.forLanguageTag(if (code == "es") "es-CO" else code) }
}

/** The first one Keel speaks, of those that the phone asks for. English is the one most people share. */
fun languageFor(codes: List<String>): Language = codes.firstNotNullOfOrNull { c -> Language.entries.find { it.code == c } } ?: Language.En
