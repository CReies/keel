package io.creies.keel.plugins.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Sheet
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.format.listed
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.plugins.domain.installAll
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.rememberDoing
import io.creies.keel.session.screen.rememberAsked
import io.creies.keel.settings.domain.SettingsPart

/** Before importing: that the plugins of their banks are missing, and how to have them. */
@Composable
fun BankNotice() {
    val model = pluginsModel()
    val plugins by model.plugins.collectAsState()
    val person by LocalSession.current.person.collectAsState()
    rememberAsked { model.load() }
    val known = plugins ?: return
    if (!known.missing && known.installed.isNotEmpty()) return
    Sheet(Modifier.padding(bottom = 20.dp).testTag("bank-notice")) {
        Title(if (known.missing) tr("Tus bancos ahora son plugins") else tr("Instala el plugin de tu banco"))
        Muted(
            if (known.missing) tr("Lo que ya importaste sigue igual. Para leer extractos nuevos, instala los que usas.")
            else tr("Así Keel lee sus extractos en PDF. Los CSV entran sin instalar nada."),
        )
        if (person?.admin == true) Install(model, known.missing) else Text(tr("Pídeselo a quien administra este Keel."))
    }
}

@Composable
private fun Install(model: PluginsViewModel, isMissing: Boolean) {
    val navigator = LocalNavigator.current
    val offers by model.offers.collectAsState()
    val asked = rememberAsked(isMissing) { if (isMissing) model.loadOffers() }
    val doing = rememberDoing()
    if (isMissing && offers == null && asked.error == null) return
    val used = offers.orEmpty().filter { it.used }
    if (used.isEmpty()) return Action(tr("Ver los plugins"), Modifier.testTag("see-plugins"), Look.Strong) { navigator.open(Place.SettingsPage(SettingsPart.Plugins)) }
    Text(used.map { it.name }.listed(), fontWeight = Strong)
    val sites = used.flatMap { it.newSites }.distinct()
    if (sites.isNotEmpty()) Text(tr("Keel pedirá precios a {listed}, sin decir cuánto tienes.", "listed" to sites.listed()))
    Action(if (doing.busy) tr("Instalando…") else installAll(used.size), Modifier.testTag("install-used"), Look.Strong, !doing.busy) { doing.run { model.installAll(used) } }
}
