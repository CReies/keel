package io.creies.keel.language.data

import io.creies.keel.core.language.Language
import io.creies.keel.core.network.Http
import kotlinx.serialization.Serializable

/** Empty until the person says it: each device then uses its own. */
@Serializable
data class LanguageChoice(val language: Language? = null)

class LanguageApi(private val http: Http) {
    suspend fun language(): LanguageChoice = http.get(LanguageChoice.serializer(), "/language")

    suspend fun save(l: Language): LanguageChoice = http.write(LanguageChoice.serializer(), "PUT", "/language", LanguageChoice.serializer(), LanguageChoice(l))
}
