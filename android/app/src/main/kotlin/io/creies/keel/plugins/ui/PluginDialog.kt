package io.creies.keel.plugins.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.listed
import io.creies.keel.plugins.domain.Plugin
import io.creies.keel.plugins.domain.PluginSource
import io.creies.keel.plugins.domain.originOf
import io.creies.keel.session.rememberSaving

/** What a plugin is and what it can do, before installing it or taking it away. */
@Composable
internal fun PluginDialog(shown: Shown, model: PluginsViewModel) {
    val close = { model.show(null) }
    when (shown) {
        is Shown.Installed -> RemoveDialog(shown.plugin, close) { model.remove(shown.plugin) }
        is Shown.Offer -> shown.offer.let { o ->
            AskDialog("Instalar «${o.name}»", "Instalar", "Instalando…", Look.Strong, close, { model.install(o) }) { About(originOf(o.version, o.author, PluginSource.Official), isReviewed = true) }
        }
        is Shown.File -> shown.preview.let { (plugin, replaces) ->
            AskDialog("Instalar «${plugin.name}»", if (replaces == null) "Instalar" else "Reemplazar", "Instalando…", Look.Strong, close, { model.install(shown) }) {
                About(originOf(plugin.version, plugin.author, PluginSource.File), isReviewed = false)
                Text(readsOf(plugin) + if (replaces == null) "" else " Reemplaza la versión $replaces que ya tienes.")
            }
        }
    }
}

private fun readsOf(p: Plugin) = "Lee ${p.products.map { it.name }.listed()}."

@Composable
private fun RemoveDialog(plugin: Plugin, close: () -> Unit, remove: suspend () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    val about = @Composable {
        About(originOf(plugin.version, plugin.author, plugin.source), isReviewed = plugin.source == PluginSource.Official)
        Text(readsOf(plugin))
        if (sure) Text("Lo que ya importaste se queda. Para leer más extractos de ${plugin.name} habrá que instalarlo otra vez.")
    }
    if (sure) AskDialog(plugin.name, "Sí, quitar ${plugin.name}", "Quitando…", Look.Danger, close, remove, about)
    else PluginAlert(plugin.name, close, about) { Action("Quitar", Modifier.testTag("remove-plugin"), Look.Danger) { sure = true } }
}

/** If it fails, it stays with the reason. */
@Composable
private fun AskDialog(title: String, yes: String, meanwhile: String, look: Look, close: () -> Unit, run: suspend () -> Unit, content: @Composable () -> Unit) {
    val saving = rememberSaving()
    PluginAlert(title, close, { content(); saving.error?.let { Problem(it) } }) {
        Action(if (saving.busy) meanwhile else yes, Modifier.testTag("plugin-yes"), look, !saving.busy) { saving.save(isReady = true, then = close, run) }
    }
}

@Composable
private fun PluginAlert(title: String, close: () -> Unit, content: @Composable () -> Unit, confirm: @Composable () -> Unit) = AlertDialog(
    onDismissRequest = close,
    // It is another window: what the app says of its tags does not reach it.
    modifier = Modifier.semantics { testTagsAsResourceId = true },
    title = { Text(title) },
    text = { Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) { content() } },
    confirmButton = confirm,
    dismissButton = { Action("Cerrar", Modifier.testTag("close-plugin"), Look.Quiet, onClick = close) },
)

/** It is not a promise of whoever made it: Keel does not let it. */
@Composable
private fun About(origin: String, isReviewed: Boolean) {
    Muted(origin)
    if (!isReviewed) Column {
        Text("Nadie lo ha revisado.", fontWeight = Strong)
        Text("Instálalo solo si confías en quien lo hizo.")
    }
    Reach(Icons.Eye, "Verá completos los extractos que le des a leer.")
    Reach(Icons.Close, "No puede enviarlos: no tiene internet.")
    Reach(Icons.Close, "No guarda nada: revisas lo que leyó antes de que entre.")
}

@Composable
private fun Reach(icon: ImageVector, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Icon(icon, null, Modifier.padding(top = 2.dp).size(18.dp), palette.muted)
    Text(text)
}
