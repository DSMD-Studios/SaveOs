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

    // Solo se tocan desde el hilo principal.
    private val handler by lazy { Handler(mainLooper) }
    private var connecting = false
    private var attempt = 0          // invalida un arranque pendiente si el servicio se detiene antes

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        showForeground()
        if (session == null && !connecting) connect()
        return if (session != null || connecting) START_STICKY else START_NOT_STICKY
    }

    /**
     * Lee las listas guardadas ANTES de abrir la VPN: así la protección nace con la lista completa
     * y no hay un periodo en que todo se permita. La lectura va fuera del hilo principal.
     */
    private fun connect() {
        connecting = true
        isConnecting = true
        val thisAttempt = ++attempt
        val context = applicationContext
        thread(name = "escudo-arranque") {
            val blocklist = try {
                ListRepository.load(context)
            } catch (e: IOException) {
                Log.e("SaveOs", "No se pudieron leer las listas guardadas", e)
                Blocklist(emptyList())
            }
            handler.post { if (thisAttempt == attempt) establish(blocklist) }
        }
    }

    private fun establish(blocklist: Blocklist) {
        connecting = false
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
            val detector = Detector(blocklist, Exceptions.get(this))
            val onFlagged = { decision: Decision -> BlockNotifier.report(applicationContext, decision) }
            session = TunSession(tun, detector, DohClient(), onFlagged) {
                handler.post { shutdown() }
            }.also { it.start() }
            current = session
            loadedEntries = blocklist.size
            downloadIfMissing()
            isRunning = true
            isConnecting = false
        } catch (e: Exception) {
            Log.e("SaveOs", "No se pudo iniciar la VPN", e)
            shutdown()
        }
    }

    /** Primera vez: la protección ya está activa con la lista propia; las públicas se bajan y se aplican después. */
    private fun downloadIfMissing() {
        val context = applicationContext
        if (ListRepository.updatedAt(context) != 0L) return
        thread(name = "escudo-descarga") {
            ListRepository.update(context)
            reloadLists(context)           // aunque una fuente falle, se usa la otra
        }
    }

    private fun shutdown() {
        connecting = false
        attempt++
        session?.stop()
        session = null
        current = null
        loadedEntries = 0
        isRunning = false
        isConnecting = false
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
        connecting = false
        attempt++
        session?.stop()
        session = null
        current = null
        loadedEntries = 0
        isRunning = false
        isConnecting = false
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

        /** Verdadero mientras se leen las listas y se abre la VPN: la interfaz muestra un indicador de carga. */
        var isConnecting by mutableStateOf(false)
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
