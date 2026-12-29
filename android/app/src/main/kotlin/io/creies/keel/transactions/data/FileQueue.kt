package io.creies.keel.transactions.data

import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.transactions.domain.FileView
import java.io.File
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/** Just chosen, with its content in a file of the app that may be lost. */
@Serializable
data class NewFile(val view: FileView, val path: String)

/** Attached to a transaction, and still to be sent. */
data class QueuedFile(val transaction: String, val view: FileView)

/** Where the queue of files is kept. */
interface FileShelf {
    fun files(): List<QueuedFile>
    fun putFile(f: QueuedFile)
    fun removeFile(id: String)
}

/**
 * What is attached to a transaction waits here until Keel has it, with or without a connection. Like a transaction,
 * each file has its identifier from the start, and sending it again never repeats it. The same rules as `web/src/offline/files.ts`.
 */
class FileQueue(
    private val api: FilesApi, private val shelf: FileShelf, private val folder: File,
    /** Its transaction has not left either. */
    private val isWaiting: (transaction: String) -> Boolean,
    private val door: Mutex = Mutex(),
    private val onRejected: (name: String, why: ApiError) -> Unit,
) {
    private val rows = MutableStateFlow<List<QueuedFile>>(emptyList())

    /** In the order they were chosen. */
    val list: StateFlow<List<QueuedFile>> = rows

    /** Whether there is something that can leave now. */
    val isSendable get() = rows.value.any { !isWaiting(it.transaction) }

    private val sending = Mutex()

    /** What had been left from another time. */
    suspend fun load() = change {}

    private suspend fun change(f: () -> Unit) = door.withLock {
        f()
        rows.value = shelf.files()
    }

    fun contentOf(id: String) = folder.resolve(id)

    /**
     * Keeps them before their transaction is saved, so that they are not lost if the app closes on the way. If it is
     * never saved, they are forgotten when trying to send them.
     */
    suspend fun hold(transaction: String, added: List<NewFile>) {
        if (added.isEmpty()) return
        try {
            change {
                folder.mkdirs()
                for (f in added) {
                    val content = contentOf(f.view.id)
                    // Already here if saving is tried again.
                    if (content.length() != f.view.size) File(f.path).copyTo(content, overwrite = true)
                    shelf.putFile(QueuedFile(transaction, f.view))
                }
            }
        } catch (_: IOException) {
            throw ApiError("not_kept", tr("No se pudo guardar un adjunto en este celular. Revisa si queda espacio, o quítalo y vuelve a elegirlo."))
        }
    }

    /** Once the transaction is saved. What is taken away may be here or already in Keel. */
    suspend fun change(transaction: String, added: List<NewFile>, removed: List<String>) {
        hold(transaction, added)
        if (removed.isEmpty()) return
        // If one of them is on its way, it arrives first.
        sending.withLock {
            for (id in removed) if (rows.value.any { it.view.id == id }) forget(id) else api.detach(transaction, id)
        }
    }

    private suspend fun forget(id: String) = change {
        shelf.removeFile(id)
        contentOf(id).delete()
    }

    /** After the transactions: without its transaction, Keel does not know where a file goes. Answers how many arrived. */
    suspend fun flush(): Int = sending.withLock {
        load()
        var sent = 0
        for (f in rows.value) {
            if (isWaiting(f.transaction)) continue
            val content = contentOf(f.view.id)
            try {
                if (content.isFile) {
                    api.attach(f.transaction, f.view.id, f.view.name, content)
                    sent++
                }
            } catch (e: ApiError) {
                if (isWorthWaiting(e)) break
                // Without its transaction there is nothing to say: it was discarded or deleted.
                if (e.code != "transaction_not_found") onRejected(f.view.name, e)
            }
            forget(f.view.id)
        }
        sent
    }
}
