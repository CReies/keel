package io.creies.keel.plugins.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Part
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.language.tr
import io.creies.keel.plugins.domain.OfferedPlugin
import io.creies.keel.plugins.domain.Plugins
import io.creies.keel.plugins.domain.summary
import io.creies.keel.plugins.domain.updateOf
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.rememberDoing
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.rememberAsked

/** Only the administrator gets here. */
@Composable
fun PluginSettings() {
    val model = pluginsModel()
    val plugins by model.plugins.collectAsState()
    val shown by model.shown.collectAsState()
    val asked = rememberAsked { model.load() }
    Muted(tr("Enseñan a Keel a leer los extractos de tus bancos y plataformas, y a saber cuánto vale lo que tienes. Corren aislados y no tienen internet."), Modifier.padding(horizontal = Edge))
    val known = plugins ?: return Unseen(asked)
    Installed(known, model)
    Available(model)
    ChooseFile(model)
    shown?.let { PluginDialog(it, model) }
}

@Composable
private fun Installed(plugins: Plugins, model: PluginsViewModel) {
    val offers by model.offers.collectAsState()
    Column {
        Part(tr("Instalados")) { if (plugins.installed.isEmpty()) Muted(tr("Aún no hay ninguno. Instala los de tus bancos.")) }
        plugins.installed.forEach { p ->
            val update = offers.orEmpty().updateOf(p)
            LineRow(
                Modifier.testTag("plugin-${p.id}"), onClick = { model.show(Shown.Installed(p)) }, icon = { Badge(Pictures.Bank, palette.accent) },
                end = { if (update == null) Icon(Pictures.Next, null, Modifier.size(20.dp), palette.muted) else Update(update, model) },
            ) {
                Text(p.name)
                Muted(p.summary(update?.version))
            }
        }
    }
}

@Composable
private fun Update(offer: OfferedPlugin, model: PluginsViewModel) {
    val doing = rememberDoing()
    Action(if (doing.busy) tr("Actualizando…") else tr("Actualizar"), Modifier.testTag("update-${offer.id}").semantics { contentDescription = tr("Actualizar {name}", "name" to offer.name) }, Look.Strong, !doing.busy) {
        doing.run { model.update(offer) }
    }
}

@Composable
private fun Available(model: PluginsViewModel) {
    val offers by model.offers.collectAsState()
    val asked = rememberAsked { model.loadOffers() }
    val left = offers?.filter { it.installed == null }
    Column {
        Part(tr("Disponibles")) { if (left?.isEmpty() == true) Muted(tr("Ya tienes todos los de la lista oficial.")) }
        if (left == null) Unseen(asked)
        left.orEmpty().forEach { o ->
            LineRow(
                icon = { Badge(Pictures.Bank, palette.muted) },
                end = { Action(tr("Instalar"), Modifier.testTag("install-${o.id}").semantics { contentDescription = tr("Instalar {name}", "name" to o.name) }, Look.Quiet) { model.show(Shown.Offer(o)) } },
            ) {
                Text(o.name)
                Muted(o.description)
            }
        }
    }
}

@Composable
private fun ChooseFile(model: PluginsViewModel) {
    val content = LocalContext.current.contentResolver
    val connection by LocalSession.current.connection.state.collectAsState()
    val doing = rememberDoing()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) doing.run { model.choose { content.openInputStream(uri) } }
    }
    Column(Modifier.padding(horizontal = Edge)) {
        // Android does not know the type of a plugin.
        Action(if (doing.busy) tr("Leyendo…") else tr("Instalar desde un archivo"), Modifier.testTag("plugin-file"), enabled = connection.online && !doing.busy) { picker.launch(arrayOf("*/*")) }
    }
}
