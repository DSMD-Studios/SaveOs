package dev.escudo.app

import android.content.Context
import dev.escudo.core.AllowList

/** Excepciones del usuario, guardadas en el teléfono y compartidas por todo el proceso. */
object Exceptions {
    private const val PREFS = "excepciones"
    private var cached: AllowList? = null

    @Synchronized
    fun get(context: Context): AllowList = cached ?: AllowList(
        prefs(context).all.mapNotNull { (host, until) -> (until as? Long)?.let { host to it } }.toMap()
    ).also { cached = it }

    @Synchronized
    fun allow(context: Context, host: String, until: Long) {
        get(context).allow(host, until)
        prefs(context).edit().putLong(host, until).apply()
    }

    @Synchronized
    fun remove(context: Context, host: String) {
        get(context).remove(host)
        prefs(context).edit().remove(host).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
