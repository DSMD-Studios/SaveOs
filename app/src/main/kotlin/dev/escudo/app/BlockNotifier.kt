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
import dev.escudo.core.AllowList
import dev.escudo.core.Decision
import dev.escudo.core.Throttle
import dev.escudo.core.Verdict

/**
 * Registra cada bloqueo o sospecha y avisa, sin repetirse: pop-up si hay permiso; si no, notificación
 * emergente.
 */
object BlockNotifier {
    private const val ALERT_CHANNEL = "alertas"     // emergente
    private const val QUIET_CHANNEL = "registro"    // queda en la bandeja cuando ya hubo pop-up
    private const val GROUP = "dev.escudo.app.BLOQUEOS"
    const val TEMPORARY_MS = 10L * 60 * 1000

    private val historyThrottle = Throttle(windowMs = 60_000)
    private val notificationThrottle = Throttle(windowMs = TEMPORARY_MS)

    fun report(context: Context, decision: Decision) {
        val host = decision.host
        val blocked = decision.verdict == Verdict.BLOCK
        val now = System.currentTimeMillis()
        try {
            if (historyThrottle.tryAcquire(host, now)) BlockHistory.get(context).add(host, now, blocked, decision.reason)
            if (!notificationThrottle.tryAcquire(host, now)) return
            if (OverlayAlert.canShow(context)) {
                notify(context, decision, QUIET_CHANNEL)
                OverlayAlert.show(
                    context, decision,
                    onAllow = {
                        // Bloqueado: permiso temporal. Sospechoso: "es de confianza".
                        val until = if (blocked) System.currentTimeMillis() + TEMPORARY_MS else AllowList.FOREVER
                        Exceptions.allow(context, host, until)
                        dismiss(context, host)
                    },
                    onFailure = { notify(context, decision, ALERT_CHANNEL) },
                )
            } else {
                notify(context, decision, ALERT_CHANNEL)
            }
        } catch (e: RuntimeException) {
            Log.w("SaveOs", "No se pudo avisar del bloqueo", e)     // el filtro sigue funcionando
        }
    }

    /** Tras cambiar una excepción, el siguiente bloqueo del dominio vuelve a avisar. */
    fun dismiss(context: Context, host: String) {
        notificationThrottle.forget(host)
        context.getSystemService(NotificationManager::class.java).cancel(host, 0)
        OverlayAlert.dismiss(context, host)
    }

    private fun notify(context: Context, decision: Decision, channel: String) {
        val host = decision.host
        val blocked = decision.verdict == Verdict.BLOCK
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.deleteNotificationChannel("bloqueos")       // canal anterior, sin aviso emergente
        manager.createNotificationChannel(
            NotificationChannel(ALERT_CHANNEL, "Alertas de sitios", NotificationManager.IMPORTANCE_HIGH)
        )
        manager.createNotificationChannel(
            NotificationChannel(QUIET_CHANNEL, "Registro de bloqueos", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_ACTIVITY, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notificacion)
            .setColor(context.getColor(R.color.marca))
            .setContentTitle(if (blocked) "Sitio peligroso bloqueado" else "Sitio sospechoso: no ingreses datos")
            .setContentText(host)
            .setStyle(Notification.BigTextStyle().bigText("$host\n${decision.reason}."))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setGroup(GROUP)

        if (blocked) {
            notification.addAction(action(context, host, AllowReceiver.ALLOW_TEMPORARY, "Permitir 10 min"))
            notification.addAction(action(context, host, AllowReceiver.ALLOW_ALWAYS, "Permitir siempre"))
        } else {
            notification.addAction(action(context, host, AllowReceiver.ALLOW_ALWAYS, "Es de confianza"))
        }
        manager.notify(host, 0, notification.build())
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
