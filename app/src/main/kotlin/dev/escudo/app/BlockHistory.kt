package dev.escudo.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class BlockedEntry(
    val host: String,
    val firstTime: Long,
    val lastTime: Long,
    val times: Int,
    val blocked: Boolean,
    val reason: String?,           // null en avisos guardados antes de registrar el motivo
)

/** Registro local de bloqueos. No sale del teléfono y se puede borrar. */
class BlockHistory private constructor(context: Context) :
    SQLiteOpenHelper(context, "historial.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE bloqueos (id INTEGER PRIMARY KEY AUTOINCREMENT, host TEXT NOT NULL, hora INTEGER NOT NULL, bloqueado INTEGER NOT NULL DEFAULT 1, motivo TEXT)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v2: distingue bloqueos de avisos; lo guardado antes eran bloqueos.
        if (oldVersion < 2) db.execSQL("ALTER TABLE bloqueos ADD COLUMN bloqueado INTEGER NOT NULL DEFAULT 1")
        if (oldVersion < 3) db.execSQL("ALTER TABLE bloqueos ADD COLUMN motivo TEXT")
    }

    fun add(host: String, time: Long, blocked: Boolean, reason: String) {
        val db = writableDatabase
        db.insert("bloqueos", null, ContentValues().apply {
            put("host", host)
            put("hora", time)
            put("bloqueado", if (blocked) 1 else 0)
            put("motivo", reason)
        })
        db.execSQL("DELETE FROM bloqueos WHERE id <= (SELECT MAX(id) FROM bloqueos) - $MAX_ROWS")
    }

    /** Un elemento por dominio, el más reciente primero. */
    fun recent(limit: Int): List<BlockedEntry> =
        readableDatabase.rawQuery(
            "SELECT host, MIN(hora), MAX(hora) AS ultima, COUNT(*), MAX(bloqueado), " +
                "(SELECT motivo FROM bloqueos r WHERE r.host = b.host ORDER BY r.id DESC LIMIT 1) " +
                "FROM bloqueos b GROUP BY host ORDER BY ultima DESC LIMIT ?",
            arrayOf(limit.toString()),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(
                        BlockedEntry(
                            host = cursor.getString(0),
                            firstTime = cursor.getLong(1),
                            lastTime = cursor.getLong(2),
                            times = cursor.getInt(3),
                            blocked = cursor.getInt(4) == 1,
                            reason = cursor.getString(5),
                        )
                    )
                }
            }
        }

    /** Cuántos dominios distintos se bloquearon desde [time]. */
    fun blockedSince(time: Long): Int =
        readableDatabase.rawQuery(
            "SELECT COUNT(DISTINCT host) FROM bloqueos WHERE bloqueado = 1 AND hora >= ?",
            arrayOf(time.toString()),
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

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
