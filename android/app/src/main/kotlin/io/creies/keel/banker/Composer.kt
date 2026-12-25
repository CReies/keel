package io.creies.keel.banker

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.creies.keel.app.LocalGate
import io.creies.keel.banker.data.Attached
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.format.newId
import io.creies.keel.core.network.ApiError
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What is said to the assistant: text, photos or a recording. It is kept while the camera is open, even if the phone closes the app. */
@Composable
fun Composer(busy: Boolean, reads: Boolean, listens: Boolean, explains: Boolean, onSend: suspend (id: String, text: String, files: Attached) -> Unit) {
    val context = LocalContext.current
    val gate = LocalGate.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var photos by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    // The same one until it arrives: trying again does not repeat it.
    var id by rememberSaveable { mutableStateOf(newId()) }
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    var unsent by rememberSaveable { mutableStateOf<String?>(null) }
    var unsentSeconds by rememberSaveable { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    val voice = remember { Voice(context.applicationContext) }

    fun send() {
        if (sending) return
        sending = true
        error = null
        scope.launch {
            try {
                val recorded = unsent?.let(::File)
                val files = if (recorded != null) Attached(voice = recorded, seconds = unsentSeconds) else Attached(photos.map(::File))
                onSend(id, text.trim(), files)
                id = newId()
                text = ""
                if (recorded == null) photos = arrayListOf() else unsent = null
            } catch (e: ApiError) {
                error = e.message
            } finally {
                sending = false
            }
        }
    }

    fun add(list: List<Uri>) {
        if (list.isEmpty()) return
        val room = MAX_PHOTOS - photos.size
        error = if (list.size > room) "Hasta $MAX_PHOTOS fotos por mensaje." else null
        scope.launch {
            val read = withContext(Dispatchers.IO) { list.take(room).map { runCatching { shrink(context, it).path } } }
            if (read.any { it.isFailure }) error = "Esa imagen no se pudo leer. Prueba con otra."
            photos = ArrayList(photos + read.mapNotNull { it.getOrNull() })
        }
    }

    fun record() {
        error = if (voice.start(attachedFile(context, "ogg"))) null else "No se pudo usar el micrófono. Quizá otra app lo está usando."
    }

    fun finish(keep: Boolean) {
        val recorded = voice.stop(keep) ?: return
        unsent = recorded.path
        unsentSeconds = voice.seconds.coerceAtLeast(1)
        send()
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = shot?.let(::File)
        shot = null
        if (taken && file != null) add(listOf(uriOf(context, file)))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)) { add(it) }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) record() else error = "Keel no tiene permiso para usar el micrófono. Actívalo en los ajustes de Android."
    }
    LaunchedEffect(voice.isRecording) {
        while (voice.isRecording) {
            voice.tick()
            if (voice.seconds >= Voice.LONGEST) finish(true)
            delay(250)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { voice.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { voice.resume() }
    DisposableEffect(Unit) { onDispose { voice.stop(false) } }

    if (voice.isRecording) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text("Grabando ${clock(voice.seconds)}", Modifier.weight(1f).testTag("recording"))
            Action("Descartar", look = Look.Quiet) { finish(false) }
            Action("Enviar", Modifier.testTag("send-voice"), Look.Strong) { finish(true) }
        }
        return
    }
    val disabled = sending || busy
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        error?.let { Problem(it, Modifier.testTag("error")) }
        if (unsent != null) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(if (sending) "Enviando la nota de voz…" else "Nota de voz sin enviar", Modifier.weight(1f))
                if (!sending) {
                    Action("Descartar", look = Look.Quiet) {
                        unsent = null
                        error = null
                    }
                    Action("Reintentar", look = Look.Strong, enabled = !busy, onClick = ::send)
                }
            }
        } else {
            if (photos.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    photos.forEachIndexed { i, path ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Preview(path, "Foto ${i + 1}")
                            IconAction(Icons.Close, "Quitar la foto ${i + 1}", enabled = !sending) { photos = ArrayList(photos - path) }
                        }
                    }
                }
            }
            TextEntry(
                "Mensaje", text, { text = it }, "message", placeholder = if (sending) "Enviando…" else rememberExample(text.isEmpty(), reads, listens, explains),
                lines = 2, grows = 6, showsLabel = false, limit = 4000, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences),
            )
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                val room = photos.size < MAX_PHOTOS
                if (reads) {
                    IconAction(Icons.Camera, "Tomar una foto", Modifier.testTag("camera"), enabled = !disabled && room) {
                        val file = attachedFile(context, "jpg")
                        shot = file.path
                        gate.isOutOnPurpose = true
                        if (runCatching { camera.launch(uriOf(context, file)) }.isFailure) error = "Este celular no tiene una app de cámara."
                    }
                    IconAction(Icons.Gallery, "Elegir fotos", Modifier.testTag("gallery"), enabled = !disabled && room) {
                        gate.isOutOnPurpose = true
                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
                Spacer(Modifier.weight(1f))
                if (listens && text.isBlank() && photos.isEmpty()) {
                    IconAction(Icons.Mic, "Grabar una nota de voz", Modifier.testTag("voice"), strong = true, enabled = !disabled) {
                        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) record()
                        else microphone.launch(Manifest.permission.RECORD_AUDIO)
                    }
                } else {
                    IconAction(Icons.Send, "Enviar", Modifier.testTag("send"), strong = true, enabled = !disabled && (text.isNotBlank() || photos.isNotEmpty()), onClick = ::send)
                }
            }
        }
    }
}

/** Enough for a small square on any screen, in pixels. */
private const val PREVIEW = 256

@Composable
private fun Preview(path: String, name: String) {
    val image by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
                    decoder.setTargetSampleSize(maxOf(1, minOf(info.size.width, info.size.height) / PREVIEW))
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    image?.let { Image(it, name, Modifier.size(64.dp), contentScale = ContentScale.Crop) } ?: Spacer(Modifier.size(64.dp))
}
