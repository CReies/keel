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
import io.creies.keel.core.language.tr
import io.creies.keel.plugins.domain.Plugin
import io.creies.keel.plugins.domain.PluginSource
import io.creies.keel.plugins.domain.does
import io.creies.keel.plugins.domain.originOf
import io.creies.keel.plugins.domain.reads
import io.creies.keel.session.form.rememberSaving

/** What a plugin is and what it can do, before installing it or taking it away. */
@Composable
internal fun PluginDialog(shown: Shown, model: PluginsViewModel) {
    val close = { model.show(null) }
    when (shown) {
        is Shown.Installed -> InstalledDialog(shown.plugin, model, close)
        is Shown.Offer -> shown.offer.let { o ->
            val verb = if (o.installed == null) tr("Instalar") else tr("Actualizar")
            AskDialog("$verb «${o.name}»", verb, tr("Instalando…"), Look.Strong, close, { model.install(o) }) {
                About(originOf(o.version, o.author, PluginSource.Official), isReviewed = true, o.statements, o.sites)
                if (o.installed != null) NewSites(o.newSites)
            }
        }
        is Shown.File -> shown.preview.let { (plugin, replaces, newSites) ->
            AskDialog(tr("Instalar «{value}»", "value" to plugin.name), if (replaces == null) tr("Instalar") else tr("Reemplazar"), tr("Instalando…"), Look.Strong, close, { model.install(shown) }) {
                About(originOf(plugin.version, plugin.author, PluginSource.File), isReviewed = false, plugin.reads.isNotEmpty(), plugin.prices?.sites.orEmpty())
                Text(plugin.does() + if (replaces == null) "" else " " + tr("Reemplaza la versión {replaces} que ya tienes.", "replaces" to replaces))
                if (replaces != null) NewSites(newSites)
            }
        }
    }
}

/** What changes for whoever already had it. */
@Composable
private fun NewSites(sites: List<String>) {
    if (sites.isEmpty()) return
    Text(tr("Esta versión también pregunta a {listed}.", "listed" to sites.listed()), fontWeight = Strong)
    Text(tr("Antes no lo hacía. Si el plugin usa una clave, habrá que escribirla otra vez."))
}

@Composable
private fun InstalledDialog(plugin: Plugin, model: PluginsViewModel, close: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    val reads = plugin.reads.isNotEmpty()
    val about = @Composable {
        About(originOf(plugin.version, plugin.author, plugin.source), isReviewed = plugin.source == PluginSource.Official, reads, plugin.prices?.sites.orEmpty())
        Text(plugin.does())
        if (!sure) plugin.prices?.key?.let { PluginKeyEntry(it) { key -> model.saveKey(plugin, key) } }
        if (sure) Text(
            if (reads) tr("Lo que ya importaste se queda. Para leer más extractos de {name} habrá que instalarlo otra vez.", "name" to plugin.name)
            else tr("Se conservan los últimos precios, pero ya no llegarán nuevos."),
        )
    }
    if (sure) AskDialog(plugin.name, tr("Sí, quitar {name}", "name" to plugin.name), tr("Quitando…"), Look.Danger, close, { model.remove(plugin) }, about)
    else PluginAlert(plugin.name, close, about) { Action(tr("Quitar"), Modifier.testTag("remove-plugin"), Look.Danger) { sure = true } }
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
    dismissButton = { Action(tr("Cerrar"), Modifier.testTag("close-plugin"), Look.Quiet, onClick = close) },
)

/** It is not a promise of whoever made it: Keel does not let it. */
@Composable
private fun About(origin: String, isReviewed: Boolean, statements: Boolean, sites: List<String>) {
    Muted(origin)
    if (!isReviewed) Column {
        Text(tr("Nadie lo ha revisado."), fontWeight = Strong)
        Text(tr("Instálalo solo si confías en quien lo hizo."))
    }
    if (statements) {
        Reach(Icons.Eye, tr("Verá completos los extractos que le des a leer."))
        Reach(Icons.Close, tr("No puede enviarlos: no tiene internet."))
        Reach(Icons.Close, tr("No guarda nada: revisas lo que leyó antes de que entre."))
    }
    if (sites.isNotEmpty()) Reach(Icons.Eye, tr("Keel pedirá precios a {strong}. Le llega el código y la fecha, nunca cuánto tienes.", "strong" to sites.listed()))
    if (!statements) Reach(Icons.Close, tr("No se conecta por su cuenta: Keel pregunta por él."))
}

@Composable
private fun Reach(icon: ImageVector, text: String) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Icon(icon, null, Modifier.padding(top = 2.dp).size(18.dp), palette.muted)
    Text(text)
}
