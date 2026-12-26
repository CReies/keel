package io.creies.keel.transactions.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.creies.keel.app.LocalGate
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.files.Thumbnail
import io.creies.keel.core.files.attachedFile
import io.creies.keel.core.files.nameOf
import io.creies.keel.core.files.rememberCamera
import io.creies.keel.core.files.shrink
import io.creies.keel.core.files.uriOf
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Session
import io.creies.keel.transactions.data.NewFile
import io.creies.keel.transactions.data.QueuedFile
import io.creies.keel.transactions.domain.FileView
import io.creies.keel.transactions.domain.Transaction
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_FILES = 10
private const val MAX_SIZE = 10L * 1024 * 1024
private const val ANY = "application/octet-stream"
private val PHOTOS = setOf("image/jpeg", "image/png", "image/webp")

/** `340 KB` or `1,5 MB` */
fun sizeOf(bytes: Long): String {
    if (bytes < 1024 * 1024) return "${maxOf(1L, (bytes + 512) / 1024)} KB"
    val tenths = (bytes * 10 + 512 * 1024) / (1024 * 1024)
    return "${tenths / 10},${tenths % 10} MB"
}

/** What a form shows: those of Keel, those to be sent and those just chosen. One that leaves meanwhile is in two places for a moment. */
fun filesOf(saved: List<FileView>, queued: List<FileView>, added: List<FileView>, removed: List<String>): List<FileView> =
    (saved + queued + added).filter { it.id !in removed }.distinctBy { it.id }

/** How many a transaction has, with those Keel does not have yet. */
fun countFiles(m: Transaction, queued: List<QueuedFile>): Int =
    filesOf(m.files, queued.filter { it.transaction == m.id }.map { it.view }, emptyList(), emptyList()).size

/** The photos and documents of something, to open them. `local` finds those that are on this phone. */
@Composable
fun FileList(files: List<FileView>, local: (String) -> File? = { null }, end: @Composable (FileView) -> Unit = {}) {
    val session = LocalSession.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (files.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        files.forEach { f ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).clickable(onClickLabel = "Abrir") {
                        scope.launch {
                            try {
                                if (!show(context, f, local(f.id) ?: bring(session, context, f))) session.notices.say("Este celular no tiene una app para abrir ese archivo.")
                            } catch (e: ApiError) {
                                session.forgetIfClosed(e)
                                session.notices.say(e.message.orEmpty())
                            }
                        }
                    },
                    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                ) {
                    Picture(f, local(f.id))
                    Column(Modifier.weight(1f)) {
                        Text(f.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Muted(sizeOf(f.size))
                    }
                }
                end(f)
            }
        }
    }
}

@Composable
private fun Picture(f: FileView, here: File?) {
    val session = LocalSession.current
    val context = LocalContext.current
    val isPhoto = f.mime in PHOTOS
    val path by produceState(here?.path.takeIf { isPhoto }, f.id) {
        if (!isPhoto || value != null) return@produceState
        value = try {
            bring(session, context, f).path
        } catch (_: ApiError) {
            null
        }
    }
    path?.let { return Thumbnail(it, null, 48.dp) }
    Box(Modifier.size(48.dp).background(palette.track, finish.chip), Alignment.Center) { Muted(extensionOf(f.name).uppercase().ifEmpty { "···" }) }
}

/** The end of a name, if it is short enough to be one. */
fun extensionOf(name: String): String = name.substringAfterLast('.', "").takeIf { it.length in 1..4 && it.all(Char::isLetterOrDigit) }.orEmpty()

/** A file of Keel on this phone. It never changes: once is enough while the phone does not clear it. */
private suspend fun bring(session: Session, context: Context, f: FileView): File = withContext(Dispatchers.IO) {
    val file = attachedFile(context, extensionOf(f.name).ifEmpty { "bin" }, f.id)
    if (!file.isFile) {
        // Apart until it is whole.
        val part = attachedFile(context, "part")
        try {
            session.client.http.download("/files/${f.id}") { part.outputStream() }
            part.renameTo(file)
        } finally {
            part.delete()
        }
    }
    file
}

/** With the app the phone has for it. Coming back late asks for the PIN, as from any other. */
private fun show(context: Context, f: FileView, file: File): Boolean {
    val type = f.mime.takeIf { it != ANY } ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extensionOf(f.name).lowercase()) ?: ANY
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uriOf(context, file, f.name), type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return runCatching { context.startActivity(intent) }.isSuccess
}

private class WrongSize : IOException()

/** Images are made smaller, as those for the Banker. One that cannot be read here is kept as it is. */
private fun prepare(context: Context, from: Uri, name: String, id: String): NewFile {
    val type = context.contentResolver.getType(from) ?: ANY
    val small = if (type.startsWith("image/")) runCatching { shrink(context, from) }.getOrNull() else null
    if (small != null) return NewFile(FileView(id, "${name.substringBeforeLast('.')}.jpg", "image/jpeg", small.length()), small.path)
    val file = attachedFile(context, "copy")
    val input = context.contentResolver.openInputStream(from) ?: throw IOException()
    input.use { source ->
        file.outputStream().use { to ->
            val piece = ByteArray(64 * 1024)
            var size = 0L
            while (true) {
                val n = source.read(piece)
                if (n < 0) break
                size += n
                // Not the whole of a long video, only to say no.
                if (size > MAX_SIZE) break
                to.write(piece, 0, n)
            }
            if (size == 0L || size > MAX_SIZE) {
                file.delete()
                throw WrongSize()
            }
        }
    }
    return NewFile(FileView(id, name, type, file.length()), file.path)
}

/** What goes with a transaction. Nothing changes until it is saved. */
@Composable
fun Attachments(files: List<FileView>, local: (String) -> File?, reading: Boolean, onReading: (Boolean) -> Unit, onAdd: (List<NewFile>) -> Unit, onRemove: (String) -> Unit) {
    val context = LocalContext.current
    val gate = LocalGate.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }

    fun add(list: List<Uri>, name: String? = null) {
        if (list.isEmpty()) return
        val room = maxOf(0, MAX_FILES - files.size)
        onReading(true)
        scope.launch {
            // Sorted by it: in the order they were chosen.
            val now = System.currentTimeMillis()
            val read = withContext(Dispatchers.IO) {
                list.take(room).mapIndexed { i, uri -> runCatching { prepare(context, uri, name ?: nameOf(context, uri), newId(now + i)) } }
            }
            val failures = read.mapNotNull { it.exceptionOrNull() }
            error = when {
                failures.any { it is WrongSize } -> "Cada archivo puede pesar hasta 10 MB y no puede estar vacío."
                failures.isNotEmpty() -> "Ese archivo no se pudo leer. Prueba con otro."
                list.size > room -> "Un movimiento admite hasta $MAX_FILES adjuntos."
                else -> null
            }
            onAdd(read.mapNotNull { it.getOrNull() })
            onReading(false)
        }
    }

    val camera = rememberCamera(onMissing = { error = "Este celular no tiene una app de cámara." }) { add(listOf(it), "Foto ${today()}.jpg") }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_FILES)) { add(it) }
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { add(it) }
    Column(Modifier.testTag("attachments"), Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            val enabled = !reading && files.size < MAX_FILES
            Muted(if (reading) "Leyendo…" else "Adjuntos", Modifier.weight(1f))
            IconAction(Icons.Camera, "Adjuntar una foto con la cámara", Modifier.testTag("attach-camera"), enabled = enabled, onClick = camera)
            IconAction(Icons.Gallery, "Adjuntar fotos", Modifier.testTag("attach-gallery"), enabled = enabled) {
                gate.isOutOnPurpose = true
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            IconAction(Icons.Paper, "Adjuntar documentos", Modifier.testTag("attach-document"), enabled = enabled) {
                gate.isOutOnPurpose = true
                if (runCatching { documents.launch(arrayOf("*/*")) }.isFailure) error = "Este celular no tiene una app para elegir documentos."
            }
        }
        FileList(files, local) { f -> IconAction(Icons.Close, "Quitar ${f.name}") { onRemove(f.id) } }
        error?.let { Problem(it) }
    }
}
