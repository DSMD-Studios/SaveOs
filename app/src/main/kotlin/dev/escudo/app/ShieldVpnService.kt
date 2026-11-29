package dev.escudo.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.system.OsConstants
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.escudo.core.Blocklist
import dev.escudo.core.Decision
import dev.escudo.core.Detector
import java.io.IOException
import kotlin.concurrent.thread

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
            ListUpdateJob.schedule(this)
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
            val detector = Detector(Blocklist(emptyList()), Exceptions.get(this))
            val onFlagged = { decision: Decision -> BlockNotifier.report(applicationContext, decision) }
            session = TunSession(tun, detector, DohClient(), onFlagged) {
                Handler(mainLooper).post { shutdown() }
            }.also { it.start() }
            current = session
            loadLists()
            isRunning = true
        } catch (e: Exception) {
            Log.e("SaveOs", "No se pudo iniciar la VPN", e)
            shutdown()
        }
    }

    /** Las listas son grandes: se cargan fuera del hilo principal, y se descargan si aún no hay. */
    private fun loadLists() {
        val context = applicationContext
        thread(name = "escudo-carga") {
            reloadLists(context)
            if (ListRepository.updatedAt(context) == 0L) {
                ListRepository.update(context)
                reloadLists(context)       // aunque una fuente falle, se usa la otra
            }
        }
    }

    private fun shutdown() {
        session?.stop()
        session = null
        current = null
        loadedEntries = 0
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
            .setSmallIcon(R.drawable.ic_notificacion)
            .setContentTitle("SaveOs activo")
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
        current = null
        loadedEntries = 0
        isRunning = false
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "dev.escudo.app.STOP"

        @Volatile
        private var current: TunSession? = null

        /** Vuelve a leer las listas y las aplica a la sesión activa, si la hay. */
        @Synchronized
        fun reloadLists(context: Context) {
            val target = current ?: return
            try {
                val blocklist = ListRepository.load(context)
                target.detector = Detector(blocklist, Exceptions.get(context))
                loadedEntries = blocklist.size
            } catch (e: IOException) {
                Log.e("SaveOs", "No se pudieron cargar las listas", e)
            }
        }

        // Estado observable: la interfaz se redibuja sola cuando el servicio cambia.
        var isRunning by mutableStateOf(false)
            private set

        /** Dominios cargados en la sesión actual. */
        var loadedEntries by mutableIntStateOf(0)
            private set

        private const val VPN_ADDRESS = "10.111.0.1"
        private const val DNS_ADDRESS = "10.111.0.2"
        private const val CHANNEL_ID = "estado"
        private const val NOTIFICATION_ID = 1
    }
}
