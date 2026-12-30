package io.creies.keel.language.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Part
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.language.Language
import io.creies.keel.core.language.choose
import io.creies.keel.core.language.language
import io.creies.keel.core.language.tr
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.rememberDoing

/** Each one with its own name: whoever cannot read this screen still finds theirs. */
@Composable
private fun LanguagePick(help: String? = null, enabled: Boolean = true, onPick: (Language) -> Unit) =
    Pick(tr("Idioma"), Language.entries.map { Option(it, it.label) }, language, { if (it != language) onPick(it) }, "language", help = help, enabled = enabled)

/** Before getting in: only for this phone. */
@Composable
fun PhoneLanguage() {
    val context = LocalContext.current
    LanguagePick { choose(context, it) }
}

/** For everything of this person. */
@Composable
fun LanguageSettings() {
    val session = LocalSession.current
    val doing = rememberDoing()
    Part(tr("Idioma de Keel")) {
        LanguagePick(tr("También el de la app, el Banker y los bots. Lo que escribiste no cambia."), enabled = !doing.busy) { l -> doing.run { session.languages.save(l) } }
    }
}
