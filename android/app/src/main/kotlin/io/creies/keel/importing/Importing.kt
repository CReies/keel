package io.creies.keel.importing

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import io.creies.keel.api.Client
import io.creies.keel.api.Cutoff
import io.creies.keel.api.ParsedStatements
import io.creies.keel.api.ProductStatements
import io.creies.keel.api.Reading
import io.creies.keel.api.Statement
import io.creies.keel.api.StatementText
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.network.ApiError
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What is left to review, in order. */
sealed interface ImportPart {
    val id: String

    class Actual(override val id: String, val file: NamedFile, val statements: List<ProductStatements>) : ImportPart
    class Statements(override val id: String, val name: String, val products: List<ProductStatements>) : ImportPart
    class Csv(override val id: String, val name: String, val text: String) : ImportPart
    class Categories(override val id: String, val text: String) : ImportPart
}

/** The files, with the text of the PDFs that could be opened. */
class Loaded(val files: Sorted, val texts: List<StatementText>, val locked: List<NamedFile>, val broken: List<String>)

sealed interface Step {
    class Start(val error: String? = null) : Step
    class Reading(val done: Int, val total: Int) : Step
    class Password(val loaded: Loaded, val failed: Boolean) : Step
    class Review(val parts: List<ImportPart>, val unrecognized: List<String>) : Step
}

private const val NOTHING = "Ninguno de esos archivos se reconoce. Sirven extractos de Nequi, Nu, Rappi y Davivienda, el ZIP de Actual y archivos CSV."

/** An import under way. It outlives the screen, not the app: the files are never kept in the phone. */
class Importing(private val client: Client, private val scope: CoroutineScope) {
    private val now = MutableStateFlow<Step>(Step.Start())
    val step: StateFlow<Step> = now
    private var job: Job? = null

    private fun run(f: suspend () -> Unit) {
        job?.cancel()
        job = scope.launch {
            try {
                f()
            } catch (e: ApiError) {
                now.value = Step.Start(e.message)
            } catch (_: IOException) {
                now.value = Step.Start("No se pudo leer el archivo. Elígelo otra vez.")
            }
        }
    }

    fun choose(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        val app = context.applicationContext
        run {
            now.value = Step.Reading(0, uris.size)
            val tooLarge = mutableListOf<String>()
            val sorted = withContext(Dispatchers.IO) {
                sort(uris.mapNotNull { uri ->
                    val name = nameOf(app, uri)
                    val data = app.contentResolver.openInputStream(uri)?.use { it.readUpTo(MAX_FILE_SIZE) }
                    if (data == null) tooLarge += name
                    data?.let { NamedFile(name, it) }
                })
            }
            read(app, Loaded(sorted, emptyList(), emptyList(), tooLarge), sorted.pdfs, null)
        }
    }

    fun unlock(context: Context, loaded: Loaded, password: String) = run { read(context.applicationContext, loaded, loaded.locked, password) }

    /** Goes on without the files that ask for a password. */
    fun skipLocked(loaded: Loaded) = run { prepare(loaded) }

    private suspend fun read(context: Context, before: Loaded, pdfs: List<NamedFile>, password: String?) {
        val texts = before.texts.toMutableList()
        val broken = before.broken.toMutableList()
        val locked = mutableListOf<NamedFile>()
        if (pdfs.isNotEmpty()) {
            val reader = withContext(Dispatchers.Main) { PdfReader(context) }
            try {
                pdfs.forEachIndexed { i, p ->
                    now.value = Step.Reading(i, pdfs.size)
                    val text = reader.read(p.data, password)
                    if (text.locked) locked += p else if (text.broken) broken += p.name else texts += StatementText(p.name, text.lines)
                }
            } finally {
                withContext(NonCancellable + Dispatchers.Main) { reader.close() }
            }
        }
        val loaded = Loaded(before.files, texts, locked, broken)
        if (locked.isNotEmpty()) now.value = Step.Password(loaded, failed = password != null) else prepare(loaded)
    }

    private suspend fun prepare(l: Loaded) {
        now.value = Step.Reading(0, 1)
        val parsed = if (l.texts.isEmpty()) ParsedStatements(emptyList(), emptyList()) else client.imports.parseStatements(l.texts)
        val parts = buildList {
            if (l.files.actual != null) add(ImportPart.Actual(newId(), l.files.actual, parsed.products))
            else if (parsed.products.isNotEmpty()) add(ImportPart.Statements(newId(), pluralize(l.texts.size, "extracto"), parsed.products))
            l.files.csv.forEach { add(if (isCashew(it.text)) ImportPart.Categories(newId(), it.text) else ImportPart.Csv(newId(), it.name, it.text)) }
        }
        now.value = if (parts.isEmpty()) Step.Start(NOTHING) else Step.Review(parts, l.files.unrecognized + l.broken + parsed.unread + l.locked.map { it.name })
    }

    fun finish(part: ImportPart) {
        val s = now.value as? Step.Review ?: return
        val left = s.parts.filter { it.id != part.id }
        now.value = if (left.isEmpty()) Step.Start() else Step.Review(left, emptyList())
    }

    fun leave() {
        job?.cancel()
        now.value = Step.Start()
    }
}

private fun nameOf(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        ?: uri.lastPathSegment.orEmpty()

fun readingFor(p: ProductStatements, account: String) = Reading(
    account, p.product, p.statements.flatMap { it.rows }, p.statements.map { Cutoff(it.to, it.finalBalance) }, cards = p.statements.mapNotNull { it.card },
)

/** The balance and date a new account starts with so that the first statement matches. */
fun openingFor(s: Statement): Pair<Long, String> =
    s.finalBalance - s.unexplained - s.rows.sumOf { it.amount } to if (s.rows.isEmpty()) s.to else addDays(s.from, -1)
