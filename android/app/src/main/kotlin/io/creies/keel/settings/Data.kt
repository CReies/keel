package io.creies.keel.settings

import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import io.creies.keel.api.BackupFile
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.dayOf
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.timeOf
import io.creies.keel.core.network.ApiError
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Unseen
import io.creies.keel.session.rememberAsked
import io.creies.keel.session.rememberDoing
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
    val session = LocalSession.current
    val context = LocalContext.current
    var path by rememberSaveable { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(type)) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val from = path
        session.notices.say("Descargando…")
        session.writer.act {
            try {
                session.client.http.download(from) { context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException() }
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
    val download = rememberDownload("application/octet-stream", "Copia descargada")
    var list by remember { mutableStateOf<List<BackupFile>?>(null) }
    val asked = rememberAsked { list = session.client.backups.backups() }
    Header("Copias de seguridad", onBack = navigator::back)
    val all = list ?: return Unseen(asked)
    Page(Modifier.fillMaxSize().testTag("backup-list"), 32.dp) {
        item("head") {
            Column(Modifier.padding(start = Edge, end = Edge, bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
                Text("Cada copia tiene todo lo que hay en Keel y sirve para restaurarlo en otra instalación. Se guarda una cada día y otra antes de cada importación.")
                Muted("Trae tus finanzas completas: guárdala en un lugar que sea solo tuyo.")
                Action(if (doing.busy) "Copiando…" else "Copiar ahora", Modifier.testTag("copy-now"), Look.Strong, !doing.busy && connection.online) {
                    doing.run {
                        list = session.client.backups.backUp()
                        session.notices.say("Copia guardada")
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
                    Muted((if (b.name.startsWith("before-import")) "Antes de importar. " else if (b.name.startsWith("before-undo")) "Antes de deshacer. " else "") + megabytes(b.bytes))
                }
            }
        }
    }
}
