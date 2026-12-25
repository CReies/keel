package io.creies.keel.importing

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.creies.keel.LocalKeel
import io.creies.keel.LocalNavigator
import io.creies.keel.api.ImportRecord
import io.creies.keel.schedules.rememberDoing
import io.creies.keel.shared.Action
import io.creies.keel.shared.Badge
import io.creies.keel.shared.Edge
import io.creies.keel.shared.Gauge
import io.creies.keel.shared.Header
import io.creies.keel.shared.LineRow
import io.creies.keel.shared.Look
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Pictures
import io.creies.keel.shared.Problem
import io.creies.keel.shared.Rule
import io.creies.keel.shared.Sheet
import io.creies.keel.shared.Strong
import io.creies.keel.shared.TextEntry
import io.creies.keel.shared.Title
import io.creies.keel.shared.Unseen
import io.creies.keel.shared.below
import io.creies.keel.shared.dayOf
import io.creies.keel.shared.palette
import io.creies.keel.shared.pluralize
import io.creies.keel.shared.rememberAsked
import io.creies.keel.shared.shortDate
import io.creies.keel.transactions.Buttons

@Composable
fun ImportScreen() {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val step by keel.importing.step.collectAsState()
    Header("Importar", onBack = navigator::back) {
        if (step is Step.Review) Action("Salir", Modifier.testTag("leave-import"), Look.Quiet) { keel.importing.leave() }
    }
    when (val s = step) {
        is Step.Start -> Choose(s.error)
        is Step.Reading -> Column(Modifier.padding(Edge), Arrangement.spacedBy(12.dp)) {
            Text(if (s.total > 1) "Leyendo ${s.done + 1} de ${s.total} archivos…" else "Leyendo el archivo…")
            Gauge((s.done + 0.5f) / s.total, palette.accent, height = 10.dp)
        }
        is Step.Password -> AskPassword(s)
        is Step.Review -> {
            val part = s.parts.first()
            key(part.id) { Review(part, s.unrecognized, hasNext = s.parts.size > 1) { keel.importing.finish(part) } }
        }
    }
}

@Composable
private fun Review(part: ImportPart, unrecognized: List<String>, hasNext: Boolean, onDone: () -> Unit) {
    val left: LazyListScope.() -> Unit = {
        if (unrecognized.isNotEmpty()) item("unrecognized") {
            Sheet(Modifier.padding(bottom = 12.dp)) {
                Text(if (unrecognized.size == 1) "1 archivo queda por fuera" else "${unrecognized.size} archivos quedan por fuera", fontWeight = Strong)
                unrecognized.take(12).forEach { Muted(it) }
            }
        }
    }
    when (part) {
        is ImportPart.Statements -> ReviewStatements(part, left, hasNext, onDone)
        is ImportPart.Csv -> ReviewCsv(part, left, hasNext, onDone)
        is ImportPart.Categories -> ReviewCategories(part, left, hasNext, onDone)
        is ImportPart.Actual -> ReviewActual(part, left, hasNext, onDone)
    }
}

@Composable
private fun Choose(error: String?) {
    val keel = LocalKeel.current
    val context = LocalContext.current
    val connection by keel.connection.collectAsState()
    var history by remember { mutableStateOf<List<ImportRecord>?>(null) }
    val asked = rememberAsked { history = keel.client.imports() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { keel.importing.choose(context, it) }
    LazyColumn(Modifier.fillMaxSize().testTag("imports"), contentPadding = PaddingValues(bottom = 32.dp + below)) {
        item("choose") {
            Column(Modifier.padding(start = Edge, end = Edge, bottom = 20.dp), Arrangement.spacedBy(12.dp)) {
                Text("Extractos en PDF, uno o varios, o todos en un ZIP. También el ZIP que exporta Actual y archivos CSV. Del CSV de Cashew entran las categorías.")
                if (error != null) Problem(error)
                // By name: each app calls the type of a CSV in its own way.
                Action("Elegir archivos", Modifier.testTag("choose-files"), Look.Strong, connection.online) { picker.launch(arrayOf("*/*")) }
                Muted(if (connection.online) "Verás qué entra antes de guardar nada. Los PDF se abren en este celular y no salen de él: Keel solo recibe su texto." else "Para importar necesitas conexión con Keel.")
            }
        }
        val list = history
        if (list == null) item("wait") { Unseen(asked) }
        else if (list.isNotEmpty()) {
            item("title") { Title("Importaciones anteriores", Modifier.padding(start = Edge, end = Edge, bottom = 10.dp)) }
            items(list, { it.id }) { PastImport(it) }
        }
    }
}

@Composable
private fun PastImport(i: ImportRecord) {
    val keel = LocalKeel.current
    val connection by keel.connection.collectAsState()
    val doing = rememberDoing()
    var confirming by remember { mutableStateOf(false) }
    val many = pluralize(i.transactions, "movimiento")
    Column(Modifier.animateContentSize()) {
        Column(Modifier.padding(horizontal = Edge)) { Rule() }
        LineRow(
            icon = { Badge(Pictures.Import, if (i.undone) palette.muted else palette.accent) },
            end = { if (!i.undone && !confirming) Action("Deshacer", Modifier.testTag("undo-import"), Look.Quiet) { confirming = true } },
        ) {
            Text(i.file)
            Muted("${shortDate(dayOf(i.createdAt))}. ${if (i.undone) "Deshecha." else if (i.transactions > 0) "Creó $many." else "No creó movimientos."}")
        }
        if (confirming && !i.undone) Column(Modifier.padding(horizontal = Edge)) {
            Text("${if (i.transactions > 0) "Se eliminan $many" else "Se quita"} y todo lo que creó esta importación. Antes se guarda una copia.")
            Buttons {
                Action(if (doing.busy) "Deshaciendo…" else "Deshacer importación", Modifier.testTag("undo-import-yes"), Look.Danger, !doing.busy && connection.online) {
                    doing.run(then = { confirming = false }) {
                        val u = keel.client.undoImport(i.id)
                        keel.notify(if (u.kept.isEmpty()) "Importación deshecha" else "Importación deshecha. Quedan en uso: ${u.kept.joinToString(", ")}")
                    }
                }
                Action("Conservar", look = Look.Quiet) { confirming = false }
            }
        }
    }
}

@Composable
private fun AskPassword(s: Step.Password) {
    val importing = LocalKeel.current.importing
    val context = LocalContext.current
    // Never kept: it is used here and forgotten.
    var password by remember { mutableStateOf("") }
    val locked = s.loaded.locked
    val one = locked.size == 1
    fun open() {
        if (password.isNotEmpty()) importing.unlock(context, s.loaded, password)
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Edge), Arrangement.spacedBy(16.dp)) {
        Text("${if (one) "${locked[0].name} pide contraseña." else "${locked.size} archivos piden contraseña."} Suele ser tu número de documento.")
        TextEntry(
            "Contraseña del PDF", password, { password = it }, "pdf-password", help = "Se usa aquí y no se guarda.", look = PasswordVisualTransformation(),
            error = if (!s.failed) null else if (one) "No abre con esa contraseña." else "${locked.size} archivos no abren con esa contraseña.",
            keyboard = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Go), actions = KeyboardActions(onGo = { open() }),
        )
        Buttons {
            Action("Abrir", Modifier.testTag("open-pdf"), Look.Strong, password.isNotEmpty(), ::open)
            Action(if (one) "Seguir sin ese archivo" else "Seguir sin esos archivos") { importing.skipLocked(s.loaded) }
        }
    }
}
