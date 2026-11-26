package dev.escudo.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.system.OsConstants
import android.util.Log
import dev.escudo.core.Blocklist
import dev.escudo.core.Detector

/**
 * VPN local que solo captura DNS: la única ruta es la del DNS virtual,
 * así que el resto del tráfico no pasa por la app.
 */
class ShieldVpnService : VpnService() {

    private var session: TunSession? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        showForeground()
        if (session == null) connect()
        return if (session != null) START_STICKY else START_NOT_STICKY
    }

    private fun connect() {
        try {
            val blocklist = assets.open("blocklist.txt").bufferedReader().useLines { Blocklist.fromLines(it) }
            val builder = Builder()
                .setSession(getString(R.string.app_name))
                .addAddress(VPN_ADDRESS, 32)
                .addDnsServer(DNS_ADDRESS)
                .addRoute(DNS_ADDRESS, 32)
                .allowFamily(OsConstants.AF_INET6)          // sin esto Android cortaría IPv6
                .setBlocking(true)
                // La propia app queda fuera: sus consultas DoH no vuelven a entrar en la VPN.
                .addDisallowedApplication(packageName)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(false)

            val tun = builder.establish() ?: error("Falta el permiso de VPN")
            session = TunSession(tun, Detector(blocklist), DohClient()) {
                Handler(mainLooper).post { shutdown() }
            }.also { it.start() }
            isRunning = true
        } catch (e: Exception) {
            Log.e("Escudo", "No se pudo iniciar la VPN", e)
            shutdown()
        }
    }

    private fun shutdown() {
        session?.stop()
        session = null
        isRunning = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun showForeground() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Estado de la protección", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Escudo activo")
            .setContentText("Filtrando consultas DNS")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    /** El usuario revocó el permiso o activó otra VPN. */
    override fun onRevoke() = shutdown()

    override fun onDestroy() {
        session?.stop()
        session = null
        isRunning = false
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "dev.escudo.app.STOP"

        @Volatile
        var isRunning = false
            private set

        private const val VPN_ADDRESS = "10.111.0.1"
        private const val DNS_ADDRESS = "10.111.0.2"
        private const val CHANNEL_ID = "estado"
        private const val NOTIFICATION_ID = 1
    }
}
