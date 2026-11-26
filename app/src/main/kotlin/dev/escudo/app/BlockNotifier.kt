package dev.escudo.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import dev.escudo.core.Throttle

/** Registra cada bloqueo y avisa al usuario, sin repetirse. */
object BlockNotifier {
    private const val CHANNEL_ID = "bloqueos"
    private const val GROUP = "dev.escudo.app.BLOQUEOS"
    const val TEMPORARY_MS = 10L * 60 * 1000

    private val historyThrottle = Throttle(windowMs = 60_000)
    private val notificationThrottle = Throttle(windowMs = TEMPORARY_MS)

    fun report(context: Context, host: String) {
        val now = System.currentTimeMillis()
        try {
            if (historyThrottle.tryAcquire(host, now)) BlockHistory.get(context).add(host, now)
            if (notificationThrottle.tryAcquire(host, now)) show(context, host)
        } catch (e: RuntimeException) {
            Log.w("Escudo", "No se pudo registrar el bloqueo", e)     // el filtro sigue funcionando
        }
    }

    /** Tras cambiar una excepción, el siguiente bloqueo del dominio vuelve a avisar. */
    fun dismiss(context: Context, host: String) {
        notificationThrottle.forget(host)
        context.getSystemService(NotificationManager::class.java).cancel(host, 0)
    }

    private fun show(context: Context, host: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Sitios bloqueados", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle("Sitio peligroso bloqueado")
            .setContentText(host)
            .setStyle(Notification.BigTextStyle().bigText("$host\nAparece en una lista de amenazas."))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setGroup(GROUP)
            .addAction(action(context, host, AllowReceiver.ALLOW_TEMPORARY, "Permitir 10 min"))
            .addAction(action(context, host, AllowReceiver.ALLOW_ALWAYS, "Permitir siempre"))
            .build()
        manager.notify(host, 0, notification)
    }

    private fun action(context: Context, host: String, actionName: String, label: String): Notification.Action {
        val intent = Intent(context, AllowReceiver::class.java)
            .setAction(actionName)
            .setData(Uri.fromParts("escudo", host, null))      // distingue un PendingIntent por dominio
        val pending = PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val builder = Notification.Action.Builder(null, label, pending)
        // Desde la pantalla bloqueada se pide desbloquear antes de permitir.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) builder.setAuthenticationRequired(true)
        return builder.build()
    }
}
