package io.creies.keel.transactions.data

import android.content.Context
import io.creies.keel.core.files.attachedFile
import io.creies.keel.core.network.Http
import io.creies.keel.transactions.domain.FileView
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The end of a name, if it is short enough to be one. */
fun extensionOf(name: String): String = name.substringAfterLast('.', "").takeIf { it.length in 1..4 && it.all(Char::isLetterOrDigit) }.orEmpty()

/** A file of Keel on this phone. It never changes: once is enough while the phone does not clear it. */
internal suspend fun Http.bring(context: Context, f: FileView): File = withContext(Dispatchers.IO) {
    val file = attachedFile(context, extensionOf(f.name).ifEmpty { "bin" }, f.id)
    if (!file.isFile) {
        // Apart until it is whole.
        val part = attachedFile(context, "part")
        try {
            download("/files/${f.id}") { part.outputStream() }
            part.renameTo(file)
        } finally {
            part.delete()
        }
    }
    file
}
