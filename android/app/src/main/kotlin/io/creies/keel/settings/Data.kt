package io.creies.keel.settings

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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.LocalKeel
import io.creies.keel.LocalNavigator
import io.creies.keel.api.ApiError
import io.creies.keel.api.BackupFile
import io.creies.keel.schedules.rememberDoing
import io.creies.keel.settings.StartOver.Step
import io.creies.keel.shared.Action
import io.creies.keel.shared.Badge
import io.creies.keel.shared.Edge
import io.creies.keel.shared.Header
import io.creies.keel.shared.LineRow
import io.creies.keel.shared.Look
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Page
import io.creies.keel.shared.Pictures
import io.creies.keel.shared.Rule
import io.creies.keel.shared.Unseen
import io.creies.keel.shared.dayOf
import io.creies.keel.shared.palette
import io.creies.keel.shared.rememberAsked
import io.creies.keel.shared.shortDate
import io.creies.keel.shared.timeOf
import java.io.IOException

/** `12,3 MB` */
fun megabytes(bytes: Long): String {
    val tenths = (bytes + 50_000) / 100_000
    return "${tenths / 10}${if (tenths % 10 == 0L) "" else ",${tenths % 10}"} MB"
}

private fun whenOf(b: BackupFile) = "${shortDate(dayOf(b.createdAt))}, ${timeOf(b.createdAt)}"

/** Asks where to leave a file of Keel and brings it there. Nothing else of the phone is read or written. */
@Composable
fun rememberDownload(type: String, notice: String): (name: String, path: String) -> Unit {
    val keel = LocalKeel.current
    val context = LocalContext.current
    var path by rememberSaveable { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(type)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val from = path
        keel.notify("Descargando…")
        keel.act {
            try {
                keel.client.download(from) { context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException() }
            } catch (e: ApiError) {
                // Half a file is of no use.
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                throw e
            }
            keel.notify(notice)
        }
    }
    return { name, from ->
        path = from
        launcher.launch(name)
    }
}

@Composable
fun BackupsScreen() {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val connection by keel.connection.collectAsState()
    val doing = rememberDoing()
    val download = rememberDownload("application/octet-stream", "Copia descargada")
    var list by remember { mutableStateOf<List<BackupFile>?>(null) }
    val asked = rememberAsked { list = keel.client.backups() }
    Header("Copias de seguridad", onBack = navigator::back)
    val all = list ?: return Unseen(asked)
    Page(Modifier.fillMaxSize().testTag("backup-list"), 32.dp) {
        item("head") {
            Column(Modifier.padding(start = Edge, end = Edge, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
                Text("Cada copia tiene todo lo que hay en Keel y sirve para restaurarlo en otra instalación. Se guarda una cada día y otra antes de cada importación.")
                Muted("Trae tus finanzas completas: guárdala en un lugar que sea solo tuyo.")
                Action(if (doing.busy) "Copiando…" else "Copiar ahora", Modifier.testTag("copy-now"), Look.Strong, !doing.busy && connection.online) {
                    doing.run {
                        list = keel.client.backUp()
                        keel.notify("Copia guardada")
                    }
                }
            }
        }
        items(all, { it.name }) { b ->
            Column(Modifier.animateItem()) {
                Column(Modifier.padding(horizontal = Edge)) { Rule() }
                LineRow(
                    icon = { Badge(Pictures.Shield, palette.accent) },
                    end = { Action("Descargar", look = Look.Quiet, enabled = connection.online) { download(b.name, "/backups/${b.name}") } },
                ) {
                    Text(whenOf(b))
                    val reason = when {
                        b.name.startsWith("before-import") -> "Antes de importar. "
                        b.name.startsWith("before-undo") -> "Antes de deshacer. "
                        b.name.startsWith("before-delete-all") -> "Antes de eliminar todo. "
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
    val keel = LocalKeel.current
    val connection by keel.connection.collectAsState()
    val ready by keel.queuesReady.collectAsState()
    val entries by keel.outbox.list.collectAsState()
    val files by keel.files.list.collectAsState()
    val blocked = startOverBlock(connection.online, entries, files)
    val flow = keel.startOver
    val step by flow.step.collectAsState()
    val busy = step == Step.Removing
    val enabled = ready && blocked == null && !busy
    DisposableEffect(flow) { onDispose { flow.cancel() } }
    Part("Empezar de cero") {
        Muted("Deja Keel como recién instalado, para volver a importar tus datos.")
        if (blocked != null) Muted(blocked)
        Action("Eliminar todo", Modifier.testTag("start-over"), Look.Danger, enabled, flow::open)
    }
    if (step == Step.Closed) return
    val explaining = step == Step.Explained
    AlertDialog(
        onDismissRequest = flow::cancel,
        title = { Text(if (explaining) "Eliminar todo" else "¿Seguro?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                if (explaining) {
                    Text("Se eliminan las cuentas y sus saldos, los movimientos, las tarjetas, los programados, las inversiones, los objetivos, los presupuestos, los préstamos, lo importado y las conversaciones con el Banker. Las categorías vuelven a las iniciales.")
                    Text("Se conservan tu contraseña, tus dispositivos, la apariencia y la configuración del Banker. Antes se guarda una copia de seguridad.")
                } else Text("No se puede deshacer desde aquí.")
                if (blocked != null && !busy) Muted(blocked)
            }
        },
        confirmButton = {
            if (explaining) Action("Continuar", Modifier.testTag("start-over-continue"), enabled = enabled, onClick = flow::proceed)
            else Action(if (busy) "Eliminando…" else "Sí, eliminar todo", Modifier.testTag("start-over-confirm"), Look.Danger, enabled, flow::confirm)
        },
        dismissButton = { Action("Cancelar", look = Look.Quiet, enabled = !busy, onClick = flow::cancel) },
    )
}
