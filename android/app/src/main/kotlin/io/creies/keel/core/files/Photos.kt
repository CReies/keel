package io.creies.keel.core.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import io.creies.keel.app.LocalGate
import io.creies.keel.core.format.newId
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_SIDE = 2000
private const val QUALITY = 85
private const val DAY = 86_400_000L

/** Photos, documents and recordings on their way, and those of Keel seen here. The phone clears it by itself if it needs room. */
private fun attached(context: Context) = File(context.cacheDir, "attached")

fun attachedFile(context: Context, extension: String, name: String = newId()): File = attached(context).apply { mkdirs() }.resolve("$name.$extension")

fun clearOldFiles(context: Context) {
    val limit = System.currentTimeMillis() - DAY
    attached(context).listFiles()?.filter { it.lastModified() < limit }?.forEach { it.delete() }
}

fun forgetAttached(context: Context) {
    attached(context).deleteRecursively()
}

/** To lend a file to another app, such as the camera or the one that opens a document. */
fun uriOf(context: Context, file: File, name: String = file.name): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file, name)

fun nameOf(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        ?: uri.lastPathSegment.orEmpty()

/** Smaller, and without the place and the camera that a photo carries inside. */
fun shrink(context: Context, photo: Uri): File {
    val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, photo)) { decoder, info, _ ->
        val scale = MAX_SIDE.toDouble() / max(info.size.width, info.size.height)
        if (scale < 1) decoder.setTargetSize(max(1, (info.size.width * scale).roundToInt()), max(1, (info.size.height * scale).roundToInt()))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    // A transparent screenshot would turn black.
    val flat = if (!image.hasAlpha()) image else createBitmap(image.width, image.height).also {
        Canvas(it).run {
            drawColor(Color.WHITE)
            drawBitmap(image, 0f, 0f, null)
        }
    }
    return attachedFile(context, "jpg").also { file -> file.outputStream().use { flat.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) } }
}

/** Opens the camera of the phone. What it takes arrives even if Android closed the app meanwhile. */
@Composable
fun rememberCamera(onMissing: () -> Unit, onTaken: (Uri) -> Unit): () -> Unit {
    val context = LocalContext.current
    val gate = LocalGate.current
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val file = shot?.let(::File)
        shot = null
        if (taken && file != null) onTaken(uriOf(context, file))
    }
    return {
        val file = attachedFile(context, "jpg")
        shot = file.path
        gate.isOutOnPurpose = true
        if (runCatching { camera.launch(uriOf(context, file)) }.isFailure) onMissing()
    }
}

/** Enough for a small square on any screen, in pixels. */
private const val PREVIEW = 256

/** A photo of this phone in a small square. Without a name, the one who reads the screen skips it. */
@Composable
fun Thumbnail(path: String, name: String?, size: Dp) {
    val image by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
                    decoder.setTargetSampleSize(maxOf(1, minOf(info.size.width, info.size.height) / PREVIEW))
                }.asImageBitmap()
            }.getOrNull()
        }
    }
    image?.let { Image(it, name, Modifier.size(size), contentScale = ContentScale.Crop) } ?: Spacer(Modifier.size(size))
}
