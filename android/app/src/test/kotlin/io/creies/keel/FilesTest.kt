package io.creies.keel

import io.creies.keel.api.ApiError
import io.creies.keel.api.ErrorDetail
import io.creies.keel.api.FileView
import io.creies.keel.api.FilesApi
import io.creies.keel.api.OFFLINE
import io.creies.keel.api.Transaction
import io.creies.keel.offline.FileQueue
import io.creies.keel.offline.FileShelf
import io.creies.keel.offline.NewFile
import io.creies.keel.offline.QueuedFile
import io.creies.keel.offline.asTransaction
import io.creies.keel.transactions.countFiles
import io.creies.keel.transactions.extensionOf
import io.creies.keel.transactions.filesOf
import io.creies.keel.transactions.sizeOf
import java.io.File
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Keeps each file once, and only in a transaction it has. */
private class FakeFiles : FilesApi {
    val transactions = mutableSetOf("t")
    val saved = LinkedHashMap<String, String>()
    var asked = 0
    var fails: String? = null

    private fun arrive(transaction: String) {
        asked++
        fails?.let { throw ApiError(ErrorDetail(it)) }
        if (transaction !in transactions) throw ApiError(ErrorDetail("transaction_not_found"))
    }

    override suspend fun attach(transaction: String, id: String, name: String, content: File): Transaction {
        arrive(transaction)
        saved[id] = "$transaction $name ${content.readText()}"
        return asTransaction(input(transaction))
    }

    override suspend fun detach(transaction: String, id: String): Transaction {
        arrive(transaction)
        saved.remove(id)
        return asTransaction(input(transaction))
    }
}

private class Drawer : FileShelf {
    val rows = LinkedHashMap<String, QueuedFile>()
    override fun files() = rows.values.sortedBy { it.view.id }
    override fun putFile(f: QueuedFile) { rows[f.view.id] = f }
    override fun removeFile(id: String) { rows.remove(id) }
}

class FilesTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val keel = FakeFiles()
    private val shelf = Drawer()
    private val waiting = mutableSetOf<String>()
    private val rejected = mutableListOf<String>()
    private val folder by lazy { File(temporary.root, "files") }
    private fun open() = FileQueue(keel, shelf, folder, { it in waiting }) { name, why -> rejected += "$name ${why.code}" }
    private val queue by lazy { open() }

    private fun chosen(id: String, content: String = "content of $id"): NewFile {
        val file = File(temporary.root, "$id.copy").apply { writeText(content) }
        return NewFile(FileView(id, "$id.pdf", "application/pdf", file.length()), file.path)
    }

    @Test
    fun `it waits for its transaction, survives an update of the app and arrives once`() = runBlocking {
        waiting += "t"
        val added = listOf(chosen("a"), chosen("b"))
        queue.hold("t", added)
        // The phone cleared what was chosen, and the app was opened again.
        added.forEach { File(it.path).delete() }
        val later = open()
        later.load()
        assertEquals(listOf("a", "b"), later.list.value.map { it.view.id })
        assertFalse(later.isSendable)
        assertEquals(0, later.flush())
        assertEquals(0, keel.asked)

        waiting.clear()
        assertTrue(later.isSendable)
        assertEquals(2, later.flush())
        assertEquals(0, later.flush())
        assertEquals(listOf("t a.pdf content of a", "t b.pdf content of b"), keel.saved.values.toList())
        assertTrue(shelf.rows.isEmpty())
        assertTrue(folder.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `several at the same time do not send it twice`() = runBlocking {
        queue.hold("t", listOf(chosen("a")))
        assertEquals(1, List(4) { async { queue.flush() } }.awaitAll().sum())
        assertEquals(1, keel.asked)
    }

    @Test
    fun `out of reach it stays, and it does not insist with the rest`() = runBlocking {
        queue.hold("t", listOf(chosen("a"), chosen("b")))
        keel.fails = OFFLINE
        assertEquals(0, queue.flush())
        assertEquals(1, keel.asked)
        assertEquals(2, queue.list.value.size)
        assertTrue(rejected.isEmpty())
        keel.fails = null
        assertEquals(2, queue.flush())
    }

    @Test
    fun `what Keel rejects is told and forgotten`() = runBlocking {
        queue.hold("t", listOf(chosen("a")))
        keel.fails = "too_many_files"
        assertEquals(0, queue.flush())
        assertEquals(listOf("a.pdf too_many_files"), rejected)
        assertTrue(queue.list.value.isEmpty())
    }

    @Test
    fun `that of a transaction that was never saved is forgotten without a word`() = runBlocking {
        queue.hold("discarded", listOf(chosen("a")))
        queue.flush()
        assertTrue(rejected.isEmpty())
        assertTrue(queue.list.value.isEmpty())
        assertTrue(folder.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `without its content it does not stop the others`() = runBlocking {
        queue.hold("t", listOf(chosen("a"), chosen("b")))
        queue.contentOf("a").delete()
        assertEquals(1, queue.flush())
        assertEquals(setOf("b"), keel.saved.keys)
        assertTrue(queue.list.value.isEmpty())
    }

    @Test
    fun `it goes to the transaction that a correction of the Banker changes`() = runBlocking {
        val a = chosen("a")
        queue.hold("proposal", listOf(a))
        queue.change("t", listOf(a), emptyList())
        assertEquals(1, queue.flush())
        assertEquals("t a.pdf content of a", keel.saved["a"])
    }

    @Test
    fun `what is taken away may be here or already in Keel`() = runBlocking {
        queue.change("t", listOf(chosen("a")), emptyList())
        queue.flush()
        queue.hold("t", listOf(chosen("b")))
        queue.change("t", emptyList(), listOf("a", "b"))
        assertTrue(keel.saved.isEmpty())
        assertTrue(queue.list.value.isEmpty())
        assertEquals(0, queue.flush())
    }

    @Test
    fun `without the chosen file nothing is saved`() = runBlocking {
        val a = chosen("a")
        File(a.path).delete()
        try {
            queue.hold("t", listOf(a))
            fail("it was kept")
        } catch (e: ApiError) {
            assertEquals("not_kept", e.code)
        }
    }

    @Test
    fun `a form shows each one once, without those taken away`() {
        fun view(id: String) = FileView(id, "$id.pdf", "application/pdf", 1)
        // The second one has just left.
        assertEquals(listOf("a", "b", "d"), filesOf(listOf(view("a"), view("b")), listOf(view("b"), view("c")), listOf(view("d")), listOf("c")).map { it.id })
        val m = asTransaction(input()).copy(files = listOf(view("a")))
        assertEquals(2, countFiles(m, listOf(QueuedFile("t", view("a")), QueuedFile("t", view("b")), QueuedFile("other", view("c")))))
    }

    @Test
    fun `sizes and extensions are read at a glance`() {
        assertEquals("1 KB", sizeOf(3))
        assertEquals("340 KB", sizeOf(340 * 1024))
        assertEquals("1,5 MB", sizeOf(1536 * 1024))
        assertEquals("pdf", extensionOf("Factura ñ.pdf"))
        assertEquals("", extensionOf("receipt"))
        assertEquals("", extensionOf("v1.0 of the paper"))
    }
}
