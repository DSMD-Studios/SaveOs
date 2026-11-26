package dev.escudo.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class BlockedEntry(val host: String, val lastTime: Long, val times: Int, val blocked: Boolean)

/** Registro local de bloqueos. No sale del teléfono y se puede borrar. */
class BlockHistory private constructor(context: Context) :
    SQLiteOpenHelper(context, "historial.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE bloqueos (id INTEGER PRIMARY KEY AUTOINCREMENT, host TEXT NOT NULL, hora INTEGER NOT NULL, bloqueado INTEGER NOT NULL DEFAULT 1)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v2: distingue bloqueos de avisos; lo guardado antes eran bloqueos.
        if (oldVersion < 2) db.execSQL("ALTER TABLE bloqueos ADD COLUMN bloqueado INTEGER NOT NULL DEFAULT 1")
    }

    fun add(host: String, time: Long, blocked: Boolean) {
        val db = writableDatabase
        db.insert("bloqueos", null, ContentValues().apply {
            put("host", host)
            put("hora", time)
            put("bloqueado", if (blocked) 1 else 0)
        })
        db.execSQL("DELETE FROM bloqueos WHERE id <= (SELECT MAX(id) FROM bloqueos) - $MAX_ROWS")
    }

    /** Un elemento por dominio, el más reciente primero. */
    fun recent(limit: Int): List<BlockedEntry> =
        readableDatabase.rawQuery(
            "SELECT host, MAX(hora) AS ultima, COUNT(*), MAX(bloqueado) FROM bloqueos GROUP BY host ORDER BY ultima DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(BlockedEntry(cursor.getString(0), cursor.getLong(1), cursor.getInt(2), cursor.getInt(3) == 1))
                }
            }
        }

    fun clear() {
        writableDatabase.delete("bloqueos", null, null)
    }

    companion object {
        private const val MAX_ROWS = 1000
        private var instance: BlockHistory? = null

        @Synchronized
        fun get(context: Context): BlockHistory =
            instance ?: BlockHistory(context.applicationContext).also { instance = it }
    }
}
