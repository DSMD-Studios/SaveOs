package dev.escudo.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import dev.escudo.core.AllowList

/** Atiende los botones de la notificación de bloqueo. No está exportado. */
class AllowReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val host = intent.data?.schemeSpecificPart ?: return
        val until = when (intent.action) {
            ALLOW_TEMPORARY -> System.currentTimeMillis() + BlockNotifier.TEMPORARY_MS
            ALLOW_ALWAYS -> AllowList.FOREVER
            else -> return
        }
        Exceptions.allow(context, host, until)
        BlockNotifier.dismiss(context, host)
        Toast.makeText(context, "Permitido: $host. Vuelve a cargar la página.", Toast.LENGTH_LONG).show()
    }

    companion object {
        const val ALLOW_TEMPORARY = "dev.escudo.app.ALLOW_TEMPORARY"
        const val ALLOW_ALWAYS = "dev.escudo.app.ALLOW_ALWAYS"
    }
}
