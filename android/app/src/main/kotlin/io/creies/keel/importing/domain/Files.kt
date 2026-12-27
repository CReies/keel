package io.creies.keel.importing.domain

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.text.Normalizer
import java.util.zip.ZipInputStream

/** The same rules as `web/src/import/files.ts`. */

class NamedFile(val name: String, val data: ByteArray)
class NamedText(val name: String, val text: String)

/** What was chosen, by what it is. The PDFs are still to be read. */
class Sorted(
    /** The ZIP that Actual exports. */
    val actual: NamedFile?,
    val csv: List<NamedText>,
    val pdfs: List<NamedFile>,
    /** Not a PDF, a CSV or an Actual copy, or they are damaged. */
    val unrecognized: List<String>,
)

const val MAX_PDF_SIZE = 25_000_000
/** What Keel accepts at once. */
const val MAX_FILE_SIZE = 64_000_000
private const val MAX_PDFS = 300

private fun ByteArray.startsWith(first: Int, second: Int) = size >= 2 && this[0] == first.toByte() && this[1] == second.toByte()

/** Banks export in UTF-8 or in the old Windows encoding, and Excel also in UTF-16. An accent apart from its letter is joined to it. */
fun decode(data: ByteArray): String = Normalizer.normalize(
    // It says by itself which of the two it is.
    if (data.startsWith(0xff, 0xfe) || data.startsWith(0xfe, 0xff)) String(data, Charsets.UTF_16) else decodeBytes(data),
    Normalizer.Form.NFC,
)

private fun decodeBytes(data: ByteArray): String = try {
    Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString().removePrefix("\ufeff")
} catch (_: CharacterCodingException) {
    String(data, Charset.forName("windows-1252"))
}

private val CASHEW = Regex("""^[^\n]*\bcategory name,subcategory name\b""")

/** The CSV that Cashew exports has its own columns for the categories. */
fun isCashew(text: String): Boolean = CASHEW.find(text) != null

private fun String.isA(vararg extensions: String) = extensions.any { endsWith(it, ignoreCase = true) }

/** Up to a limit. `null` if there is more. */
fun InputStream.readUpTo(limit: Int): ByteArray? = readNBytes(limit + 1).takeIf { it.size <= limit }

/** The PDFs inside a ZIP. `null` if it is the one of Actual. */
private fun pdfsIn(data: ByteArray): List<NamedFile>? {
    val found = mutableListOf<NamedFile>()
    ZipInputStream(data.inputStream()).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.name == "db.sqlite") return null
            if (entry.isDirectory || !entry.name.isA(".pdf") || found.size >= MAX_PDFS) continue
            val contents = zip.readUpTo(MAX_PDF_SIZE) ?: continue
            found += NamedFile(entry.name.substringAfterLast('/'), contents)
        }
    }
    return found
}

private fun contents(file: NamedFile): List<NamedFile>? = try {
    pdfsIn(file.data)
} catch (_: IOException) {
    emptyList()
} catch (_: IllegalArgumentException) {
    // Names in an encoding that is not known.
    emptyList()
}

/** The last Actual copy wins. An empty ZIP has nothing to import. */
private fun unpack(file: NamedFile, pdfs: MutableList<NamedFile>, unrecognized: MutableList<String>): NamedFile? {
    val inner = contents(file) ?: return file
    if (inner.isEmpty()) unrecognized += file.name else pdfs += inner
    return null
}

/** Recognizes each file by its name and, inside a ZIP, by what it has. */
fun sort(files: List<NamedFile>): Sorted {
    var actual: NamedFile? = null
    val csv = mutableListOf<NamedText>()
    val pdfs = mutableListOf<NamedFile>()
    val unrecognized = mutableListOf<String>()
    files.forEach { f ->
        when {
            f.name.isA(".zip") -> actual = unpack(f, pdfs, unrecognized) ?: actual
            f.name.isA(".pdf") && f.data.size <= MAX_PDF_SIZE -> pdfs += f
            f.name.isA(".csv", ".txt") -> csv += NamedText(f.name, decode(f.data))
            else -> unrecognized += f.name
        }
    }
    return Sorted(actual, csv, pdfs, unrecognized)
}
