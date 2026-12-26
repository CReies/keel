package io.creies.keel.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * The file with what stays on the phone: the last answers of Keel and what is still to be sent. Each row has an owner.
 * An update of the app never touches the outbox: change its columns only with a migration.
 */
class Database(context: Context) : SQLiteOpenHelper(context, "keel.db", null, 4) {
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
        createFiles(db)
    }

    /** What is attached to a transaction and Keel does not have yet. The content is apart, in a folder of the app. */
    private fun createFiles(db: SQLiteDatabase) =
        db.execSQL("CREATE TABLE files (id TEXT PRIMARY KEY, target TEXT NOT NULL, name TEXT NOT NULL, mime TEXT NOT NULL, size INTEGER NOT NULL, owner TEXT NOT NULL)")

    override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) {
        if (from < 2) db.execSQL("ALTER TABLE outbox ADD COLUMN occurrence TEXT")
        if (from < 3) {
            db.execSQL("ALTER TABLE outbox ADD COLUMN owner TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE saved ADD COLUMN owner TEXT NOT NULL DEFAULT ''")
        }
        if (from < 4) createFiles(db)
    }

    /** How many transactions are still to be sent, of anyone. */
    fun waiting(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM outbox WHERE discarded = 0", null).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
}
