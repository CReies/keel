package io.creies.keel.offline

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.creies.keel.api.ErrorDetail
import io.creies.keel.api.Transaction
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.json
import kotlinx.serialization.KSerializer

/**
 * What stays on the phone: the last answers of Keel and what is still to be sent.
 * An update of the app never touches the outbox: change its columns only with a migration.
 */
class Store(context: Context) : SQLiteOpenHelper(context, "keel.db", null, 2), Shelf {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        // A transaction already written survives a phone that turns off.
        db.execSQL("PRAGMA synchronous = FULL")
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE saved (key TEXT PRIMARY KEY, data TEXT NOT NULL, at INTEGER NOT NULL) WITHOUT ROWID")
        db.execSQL(
            """CREATE TABLE outbox (
                 id TEXT PRIMARY KEY, input TEXT NOT NULL, revision TEXT NOT NULL,
                 attempted INTEGER NOT NULL, discarded INTEGER NOT NULL, error TEXT, theirs TEXT, occurrence TEXT
               )""",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {
        if (from < 2) db.execSQL("ALTER TABLE outbox ADD COLUMN occurrence TEXT")
    }

    /** The last answer kept and when it was asked, if this version still understands it. */
    fun <T> read(key: String, type: KSerializer<T>): Pair<T, Long>? =
        readableDatabase.rawQuery("SELECT data, at FROM saved WHERE key = ?", arrayOf(key)).use { c ->
            if (!c.moveToFirst()) return null
            runCatching { json.decodeFromString(type, c.getString(0)) to c.getLong(1) }.getOrNull()
        }

    fun <T> write(key: String, type: KSerializer<T>, data: T, at: Long) {
        val row = ContentValues().apply {
            put("key", key)
            put("data", json.encodeToString(type, data))
            put("at", at)
        }
        writableDatabase.insertWithOnConflict("saved", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Everything except what is waiting to be sent. */
    fun forgetSaved() {
        writableDatabase.delete("saved", null, null)
    }

    override fun all(): List<Queued> =
        readableDatabase.rawQuery("SELECT id, input, revision, attempted, discarded, error, theirs, occurrence FROM outbox ORDER BY id", null).use { c ->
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

    override fun put(q: Queued) {
        val row = ContentValues().apply {
            put("id", q.id)
            put("input", json.encodeToString(TransactionInput.serializer(), q.input))
            put("revision", q.revision)
            put("attempted", q.attempted)
            put("discarded", q.discarded)
            put("error", q.error?.let { json.encodeToString(ErrorDetail.serializer(), it) })
            put("theirs", q.theirs?.let { json.encodeToString(Transaction.serializer(), it) })
            put("occurrence", q.occurrence?.let { json.encodeToString(Occurrence.serializer(), it) })
        }
        writableDatabase.insertWithOnConflict("outbox", null, row, SQLiteDatabase.CONFLICT_REPLACE)
    }

    override fun remove(id: String) {
        writableDatabase.delete("outbox", "id = ?", arrayOf(id))
    }
}
