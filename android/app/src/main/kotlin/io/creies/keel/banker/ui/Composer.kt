package io.creies.keel.banker.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.creies.keel.app.LocalGate
import io.creies.keel.banker.data.Attached
import io.creies.keel.banker.data.Voice
import io.creies.keel.banker.data.clock
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.files.Thumbnail
import io.creies.keel.core.files.attachedFile
import io.creies.keel.core.files.rememberCamera
import io.creies.keel.core.files.shrink
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_PHOTOS = 4

private fun recordingText(seconds: Int, photos: Int) =
    if (photos == 0) tr("Grabando {time}", "time" to clock(seconds)) else tr("Grabando {time}, con {count}", "time" to clock(seconds), "count" to pluralize(photos, "foto"))

/** What is said to the assistant: text or a recording, with or without photos. It is kept while the camera is open, even if the phone closes the app. */
@Composable
fun Composer(busy: Boolean, reads: Boolean, listens: Boolean, explains: Boolean, onSend: suspend (id: String, text: String, files: Attached) -> Unit) {
    val context = LocalContext.current
    val gate = LocalGate.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var photos by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    // The same one until it arrives: trying again does not repeat it.
    var id by rememberSaveable { mutableStateOf(newId()) }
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
                val files = Attached(photos.map(::File), recorded, unsentSeconds.takeIf { recorded != null })
                onSend(id, text.trim(), files)
                id = newId()
                text = ""
                photos = arrayListOf()
                unsent = null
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
        error = if (list.size > room) tr("Hasta {MAX_PHOTOS} fotos por mensaje.", "MAX_PHOTOS" to MAX_PHOTOS) else null
        scope.launch {
            val read = withContext(Dispatchers.IO) { list.take(room).map { runCatching { shrink(context, it).path } } }
            if (read.any { it.isFailure }) error = tr("Esa imagen no se pudo leer. Prueba con otra.")
            photos = ArrayList(photos + read.mapNotNull { it.getOrNull() })
        }
    }

    fun record() {
        error = if (voice.start(attachedFile(context, "ogg"))) null else tr("No se pudo usar el micrófono. Quizá otra app lo está usando.")
    }

    fun finish(keep: Boolean) {
        val recorded = voice.stop(keep) ?: return
        unsent = recorded.path
        unsentSeconds = voice.seconds.coerceAtLeast(1)
        send()
    }

    val camera = rememberCamera(onMissing = { error = tr("Este celular no tiene una app de cámara.") }) { add(listOf(it)) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PHOTOS)) { add(it) }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) record() else error = tr("Keel no tiene permiso para usar el micrófono. Actívalo en los ajustes de Android.")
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
            Text(recordingText(voice.seconds, photos.size), Modifier.weight(1f).testTag("recording"))
            Action(tr("Descartar"), look = Look.Quiet) { finish(false) }
            Action(tr("Enviar"), Modifier.testTag("send-voice"), Look.Strong) { finish(true) }
        }
        return
    }
    val disabled = sending || busy
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        error?.let { Problem(it, Modifier.testTag("error")) }
        if (unsent != null) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(if (sending) tr("Enviando la nota de voz…") else if (photos.isEmpty()) tr("Nota de voz sin enviar") else tr("Nota de voz sin enviar, con {count}", "count" to pluralize(photos.size, "foto")), Modifier.weight(1f))
                if (!sending) {
                    Action(tr("Descartar"), look = Look.Quiet) {
                        unsent = null
                        error = null
                    }
                    Action(tr("Reintentar"), look = Look.Strong, enabled = !busy, onClick = ::send)
                }
            }
        } else {
            if (photos.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    photos.forEachIndexed { i, path ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Thumbnail(path, tr("Foto {value}", "value" to i + 1), 64.dp)
                            IconAction(Icons.Close, tr("Quitar la foto {value}", "value" to i + 1), enabled = !sending) { photos = ArrayList(photos - path) }
                        }
                    }
                }
            }
            TextEntry(
                tr("Mensaje"), text, { text = it }, "message", placeholder = if (sending) tr("Enviando…") else rememberExample(text.isEmpty(), reads, listens, explains),
                lines = 2, grows = 6, showsLabel = false, limit = 4000, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences),
            )
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                val room = photos.size < MAX_PHOTOS
                if (reads) {
                    IconAction(Icons.Camera, tr("Tomar una foto"), Modifier.testTag("camera"), enabled = !disabled && room, onClick = camera)
                    IconAction(Icons.Gallery, tr("Elegir fotos"), Modifier.testTag("gallery"), enabled = !disabled && room) {
                        gate.isOutOnPurpose = true
                        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                }
                Spacer(Modifier.weight(1f))
                val isEmpty = text.isBlank() && photos.isEmpty()
                if (listens && text.isBlank()) {
                    IconAction(Icons.Mic, tr("Grabar una nota de voz"), Modifier.testTag("voice"), strong = isEmpty, enabled = !disabled) {
                        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) record()
                        else microphone.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }
                if (!listens || !isEmpty) {
                    IconAction(Icons.Send, tr("Enviar"), Modifier.testTag("send"), strong = true, enabled = !disabled && !isEmpty, onClick = ::send)
                }
            }
        }
    }
}
