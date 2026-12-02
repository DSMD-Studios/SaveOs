package dev.escudo.app

import android.content.Context
import dev.escudo.core.TrustedQrs

/**
 * QR de pago que el usuario marcó como confiables. Se guarda solo la huella (un hash), el nombre que
 * puso el usuario y el nombre del comercio que declara el QR. No sale del teléfono: la app no hace copias
 * de seguridad (`allowBackup="false"`).
 */
object TrustedQrStore {
    private const val PREFS = "qr_confiables"

    @Synchronized
    fun get(context: Context): TrustedQrs = TrustedQrs(
        prefs(context).all.mapNotNull { (fingerprint, value) ->
            (value as? String)?.let { TrustedQrs.Entry.decode(fingerprint, it) }
        }
    )

    /** @return false si el nombre queda vacío o ya hay el máximo de QR guardados. */
    @Synchronized
    fun add(context: Context, entry: TrustedQrs.Entry): Boolean {
        val updated = get(context).plus(entry) ?: return false
        val saved = updated.entries.first { it.fingerprint == entry.fingerprint }
        prefs(context).edit().putString(saved.fingerprint, saved.encode()).apply()
        return true
    }

    @Synchronized
    fun remove(context: Context, fingerprint: String) {
        prefs(context).edit().remove(fingerprint).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
