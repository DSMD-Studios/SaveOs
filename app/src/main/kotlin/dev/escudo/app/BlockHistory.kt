package dev.escudo.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class BlockedEntry(val host: String, val lastTime: Long, val times: Int)

/** Registro local de bloqueos. No sale del teléfono y se puede borrar. */
class BlockHistory private constructor(context: Context) :
    SQLiteOpenHelper(context, "historial.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE bloqueos (id INTEGER PRIMARY KEY AUTOINCREMENT, host TEXT NOT NULL, hora INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun add(host: String, time: Long) {
        val db = writableDatabase
        db.insert("bloqueos", null, ContentValues().apply {
            put("host", host)
            put("hora", time)
        })
        db.execSQL("DELETE FROM bloqueos WHERE id <= (SELECT MAX(id) FROM bloqueos) - $MAX_ROWS")
    }

    /** Un elemento por dominio, el más reciente primero. */
    fun recent(limit: Int): List<BlockedEntry> =
        readableDatabase.rawQuery(
            "SELECT host, MAX(hora) AS ultima, COUNT(*) FROM bloqueos GROUP BY host ORDER BY ultima DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(BlockedEntry(cursor.getString(0), cursor.getLong(1), cursor.getInt(2)))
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
