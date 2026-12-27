package io.creies.keel.core.database

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.core.network.json
import io.creies.keel.people.domain.Person
import io.creies.keel.transactions.data.FileShelf
import io.creies.keel.transactions.data.QueuedFile
import io.creies.keel.transactions.data.Shelf
import io.creies.keel.transactions.domain.FileView
import io.creies.keel.transactions.domain.Occurrence
import io.creies.keel.transactions.domain.Queued
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import kotlinx.serialization.KSerializer

/** Of when the app had a single user, who was the administrator. It gets its identifier as soon as Keel tells it. */
private const val FIRST = ""

/** What one person has in the file. Nobody else sees it nor sends it. */
class Store(private val file: SQLiteOpenHelper, person: Person?) : Shelf, FileShelf {
    private var owner = person?.id ?: FIRST

    @Volatile
    private var isClosed = false

    private val db by lazy { file.writableDatabase.also { if (person?.admin == true) claim(it) } }

    /** What there was before there were several users is of the administrator. */
    private fun claim(db: SQLiteDatabase) {
        val row = ContentValues().apply { put("owner", owner) }
        db.update("outbox", row, "owner = ?", arrayOf(FIRST))
        db.update("saved", row, "owner = ?", arrayOf(FIRST))
        db.update("files", row, "owner = ?", arrayOf(FIRST))
    }

    /** Whose this was is known now. */
    @Synchronized
    fun belongsTo(person: Person) {
        if (owner != FIRST) return
        val open = db
        owner = person.id
        claim(open)
    }

    /** The last answer kept and when it was asked, if this version still understands it. */
    @Synchronized
    fun <T> read(key: String, type: KSerializer<T>): Pair<T, Long>? {
        if (isClosed) return null
        return db.rawQuery("SELECT data, at FROM saved WHERE key = ? AND owner = ?", arrayOf(key, owner)).use { c ->
            if (!c.moveToFirst()) return null
            runCatching { json.decodeFromString(type, c.getString(0)) to c.getLong(1) }.getOrNull()
        }
    }

    @Synchronized
    fun <T> write(key: String, type: KSerializer<T>, data: T, at: Long) {
        // An answer that was on its way does not bring back what was forgotten.
        if (isClosed) return
        val row = ContentValues().apply {
            put("key", key)
            put("data", json.encodeToString(type, data))
            put("at", at)
            put("owner", owner)
        }
        db.insertWithOnConflict("saved", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** The session ended: everything is forgotten except what is waiting to be sent, which waits for its owner. */
    @Synchronized
    fun close() {
        isClosed = true
        db.delete("saved", "owner = ?", arrayOf(owner))
    }

    @Synchronized
    override fun all(): List<Queued> =
        db.rawQuery("SELECT id, input, revision, attempted, discarded, error, theirs, occurrence FROM outbox WHERE owner = ? ORDER BY id", arrayOf(owner)).use { c ->
            generateSequence { if (c.moveToNext()) queued(c) else null }.toList()
        }

    private fun queued(c: Cursor) = Queued(
        id = c.getString(0),
        input = json.decodeFromString(TransactionInput.serializer(), c.getString(1)),
        revision = c.getString(2),
        attempted = c.getInt(3) != 0,
        discarded = c.getInt(4) != 0,
        error = c.getString(5)?.let { json.decodeFromString(ErrorDetail.serializer(), it) },
        theirs = c.getString(6)?.let { json.decodeFromString(Transaction.serializer(), it) },
        occurrence = c.getString(7)?.let { json.decodeFromString(Occurrence.serializer(), it) },
    )

    @Synchronized
    override fun put(q: Queued) {
        val row = ContentValues().apply {
            put("id", q.id)
            put("owner", owner)
            put("input", json.encodeToString(TransactionInput.serializer(), q.input))
            put("revision", q.revision)
            put("attempted", q.attempted)
            put("discarded", q.discarded)
            put("error", q.error?.let { json.encodeToString(ErrorDetail.serializer(), it) })
            put("theirs", q.theirs?.let { json.encodeToString(Transaction.serializer(), it) })
            put("occurrence", q.occurrence?.let { json.encodeToString(Occurrence.serializer(), it) })
        }
        db.insertWithOnConflict("outbox", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    override fun remove(id: String) {
        db.delete("outbox", "id = ? AND owner = ?", arrayOf(id, owner))
    }

    @Synchronized
    override fun files(): List<QueuedFile> =
        db.rawQuery("SELECT id, target, name, mime, size FROM files WHERE owner = ? ORDER BY id", arrayOf(owner)).use { c ->
            generateSequence { if (c.moveToNext()) QueuedFile(c.getString(1), FileView(c.getString(0), c.getString(2), c.getString(3), c.getLong(4))) else null }.toList()
        }

    @Synchronized
    override fun putFile(f: QueuedFile) {
        val row = ContentValues().apply {
            put("id", f.view.id)
            put("owner", owner)
            put("target", f.transaction)
            put("name", f.view.name)
            put("mime", f.view.mime)
            put("size", f.view.size)
        }
        db.insertWithOnConflict("files", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    override fun removeFile(id: String) {
        db.delete("files", "id = ? AND owner = ?", arrayOf(id, owner))
    }
}
