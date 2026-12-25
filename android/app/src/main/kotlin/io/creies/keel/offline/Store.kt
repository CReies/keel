package io.creies.keel.offline

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.creies.keel.api.ErrorDetail
import io.creies.keel.api.Person
import io.creies.keel.api.Transaction
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.json
import kotlinx.serialization.KSerializer

/** Of when the app had a single user, who was the administrator. It gets its identifier as soon as Keel tells it. */
private const val FIRST = ""

/**
 * The file with what stays on the phone: the last answers of Keel and what is still to be sent. Each row has an owner.
 * An update of the app never touches the outbox: change its columns only with a migration.
 */
class Database(context: Context) : SQLiteOpenHelper(context, "keel.db", null, 3) {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        // A transaction already written survives a phone that turns off.
        db.execSQL("PRAGMA synchronous = FULL")
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE saved (key TEXT PRIMARY KEY, data TEXT NOT NULL, at INTEGER NOT NULL, owner TEXT NOT NULL DEFAULT '') WITHOUT ROWID")
        db.execSQL(
            """CREATE TABLE outbox (
                 id TEXT PRIMARY KEY, input TEXT NOT NULL, revision TEXT NOT NULL,
                 attempted INTEGER NOT NULL, discarded INTEGER NOT NULL, error TEXT, theirs TEXT, occurrence TEXT, owner TEXT NOT NULL DEFAULT ''
               )""",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {
        if (from < 2) db.execSQL("ALTER TABLE outbox ADD COLUMN occurrence TEXT")
        if (from < 3) {
            db.execSQL("ALTER TABLE outbox ADD COLUMN owner TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE saved ADD COLUMN owner TEXT NOT NULL DEFAULT ''")
        }
    }

    /** How many transactions are still to be sent, of anyone. */
    fun waiting(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM outbox WHERE discarded = 0", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
}

/** What one person has in the file. Nobody else sees it nor sends it. */
class Store(private val file: SQLiteOpenHelper, person: Person?) : Shelf {
    private var owner = person?.id ?: FIRST

    @Volatile
    private var isClosed = false

    private val db by lazy { file.writableDatabase.also { if (person?.admin == true) claim(it) } }

    /** What there was before there were several users is of the administrator. */
    private fun claim(db: SQLiteDatabase) {
        val row = ContentValues().apply { put("owner", owner) }
        db.update("outbox", row, "owner = ?", arrayOf(FIRST))
        db.update("saved", row, "owner = ?", arrayOf(FIRST))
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
        db.delete("saved", null, null)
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
}
