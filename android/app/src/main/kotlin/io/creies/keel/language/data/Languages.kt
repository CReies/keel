package io.creies.keel.language.data

import android.content.Context
import io.creies.keel.core.language.Language
import io.creies.keel.core.language.choose
import io.creies.keel.core.language.language

/** The language of whoever is in: the same one here, on the web, for the Banker and for the bots. */
class Languages(private val context: Context, private val api: LanguageApi) {
    /** The first device of someone says which one they read. After that, what Keel answers is what counts. */
    suspend fun refresh() {
        val chosen = api.language().language
        if (chosen == null) api.save(language) else if (chosen != language) choose(context, chosen)
    }

    suspend fun save(l: Language) {
        api.save(l)
        choose(context, l)
    }
}
