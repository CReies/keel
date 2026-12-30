package io.creies.keel.settings.ui

import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Part
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.dayOf
import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.timeOf
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.rememberDoing
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.rememberAsked
import io.creies.keel.settings.data.StartOver.Step
import io.creies.keel.settings.data.startOverBlock
import io.creies.keel.settings.domain.BackupFile
import java.io.IOException

/** `12,3 MB` */
fun megabytes(bytes: Long): String {
    val tenths = (bytes + 50_000) / 100_000
    return "${tenths / 10}${if (tenths % 10 == 0L) "" else localDecimals(".${tenths % 10}")} MB"
}

private fun whenOf(b: BackupFile) = "${shortDate(dayOf(b.createdAt))}, ${timeOf(b.createdAt)}"

/** Asks where to leave a file of Keel and brings it there. Nothing else of the phone is read or written. */
@Composable
fun rememberDownload(type: String, notice: String): (name: String, path: String) -> Unit {
    val session = LocalSession.current
    val context = LocalContext.current
    val model = backupsModel()
    var path by rememberSaveable { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(type)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val from = path
        session.notices.say(tr("Descargando…"))
        session.writer.act {
            try {
                model.download(from) { context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException() }
            } catch (e: ApiError) {
                // Half a file is of no use.
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                throw e
            }
            session.notices.say(notice)
        }
    }
    return { name, from ->
        path = from
        launcher.launch(name)
    }
}

@Composable
fun BackupsScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val doing = rememberDoing()
    val download = rememberDownload("application/octet-stream", tr("Copia descargada"))
    val model = backupsModel()
    val list by model.state.collectAsState()
    val asked = rememberAsked { model.load() }
    Header(tr("Copias de seguridad"), onBack = navigator::back)
    val all = list ?: return Unseen(asked)
    Page(Modifier.fillMaxSize().testTag("backup-list"), 32.dp) {
        item("head") {
            Column(Modifier.padding(start = Edge, end = Edge, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
                Text(tr("Cada copia tiene todo lo que hay en Keel y sirve para restaurarlo en otra instalación. Se guarda una cada día y otra antes de cada importación."))
                Muted(tr("Trae tus finanzas completas: guárdala en un lugar que sea solo tuyo."))
                Action(if (doing.busy) tr("Copiando…") else tr("Copiar ahora"), Modifier.testTag("copy-now"), Look.Strong, !doing.busy && connection.online) {
                    doing.run { model.create() }
                }
            }
        }
        items(all, { it.name }) { b ->
            Column(Modifier.animateItem()) {
                Column(Modifier.padding(horizontal = Edge)) { Rule() }
                LineRow(
                    icon = { Badge(Pictures.Shield, palette.accent) },
                    end = { Action(tr("Descargar"), look = Look.Quiet, enabled = connection.online) { download(b.name, "/backups/${b.name}") } },
                ) {
                    Text(whenOf(b))
                    val reason = when {
                        b.name.startsWith("before-import") -> tr("Antes de importar.") + " "
                        b.name.startsWith("before-undo") -> tr("Antes de deshacer.") + " "
                        b.name.startsWith("before-delete-all") -> tr("Antes de eliminar todo.") + " "
                        else -> ""
                    }
                    Muted(reason + megabytes(b.bytes))
                }
            }
        }
    }
}

@Composable
fun StartOverSettings() {
    val session = LocalSession.current
    val connection by session.connection.state.collectAsState()
    val ready by session.queuesReady.collectAsState()
    val entries by session.outbox.list.collectAsState()
    val files by session.files.list.collectAsState()
    val blocked = startOverBlock(connection.online, entries, files)
    val flow = session.startOver
    val step by flow.step.collectAsState()
    val busy = step == Step.Removing
    val enabled = ready && blocked == null && !busy
    DisposableEffect(flow) { onDispose { flow.cancel() } }
    Part(tr("Empezar de cero")) {
        Muted(tr("Deja Keel como recién instalado, para volver a importar tus datos."))
        if (blocked != null) Muted(blocked)
        Action(tr("Eliminar todo"), Modifier.testTag("start-over"), Look.Danger, enabled, flow::open)
    }
    if (step == Step.Closed) return
    val explaining = step == Step.Explained
    AlertDialog(
        onDismissRequest = flow::cancel,
        title = { Text(if (explaining) tr("Eliminar todo") else tr("¿Seguro?")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                if (explaining) {
                    Text(tr("Se eliminan las cuentas y sus saldos, los movimientos, las tarjetas, los programados, las inversiones, los objetivos, los presupuestos, los préstamos, lo importado y las conversaciones con el Banker. Las categorías vuelven a las iniciales."))
                    Text(tr("Se conservan tu contraseña, tus dispositivos, la apariencia y la configuración del Banker. Antes se guarda una copia de seguridad."))
                } else Text(tr("No se puede deshacer desde aquí."))
                if (blocked != null && !busy) Muted(blocked)
            }
        },
        confirmButton = {
            if (explaining) Action(tr("Continuar"), Modifier.testTag("start-over-continue"), enabled = enabled, onClick = flow::proceed)
            else Action(if (busy) tr("Eliminando…") else tr("Sí, eliminar todo"), Modifier.testTag("start-over-confirm"), Look.Danger, enabled, flow::confirm)
        },
        dismissButton = { Action(tr("Cancelar"), look = Look.Quiet, enabled = !busy, onClick = flow::cancel) },
    )
}
