package io.creies.keel.banker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import io.creies.keel.core.format.newId
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

const val MAX_PHOTOS = 4
private const val MAX_SIDE = 2000
private const val QUALITY = 85
private const val DAY = 86_400_000L

/** Photos and recordings on their way to the Banker. The phone clears it by itself if it needs room. */
private fun attached(context: Context) = File(context.cacheDir, "attached")

fun attachedFile(context: Context, extension: String): File = attached(context).apply { mkdirs() }.resolve("${newId()}.$extension")

fun clearOldFiles(context: Context) {
    val limit = System.currentTimeMillis() - DAY
    attached(context).listFiles()?.filter { it.lastModified() < limit }?.forEach { it.delete() }
}

fun forgetAttached(context: Context) {
    attached(context).deleteRecursively()
}

/** Where the camera may leave the photo. */
fun uriOf(context: Context, file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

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
