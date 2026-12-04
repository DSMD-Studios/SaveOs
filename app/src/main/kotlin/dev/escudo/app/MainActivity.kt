package dev.escudo.app

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import dev.escudo.app.ui.ActivityItem
import dev.escudo.app.ui.ActivityScreen
import dev.escudo.app.ui.DetailDialog
import dev.escudo.app.ui.EscudoTheme
import dev.escudo.app.ui.ExceptionItem
import dev.escudo.app.ui.ExplainScreen
import dev.escudo.app.ui.HomeScreen
import dev.escudo.app.ui.HomeState
import dev.escudo.app.ui.ListsScreen
import dev.escudo.app.ui.Protection
import dev.escudo.app.ui.SearchState
import dev.escudo.app.ui.SettingsScreen
import dev.escudo.app.ui.SettingsState
import dev.escudo.core.AllowList
import dev.escudo.core.Decision
import dev.escudo.core.Detector
import dev.escudo.core.ListSearch
import dev.escudo.core.Verdict
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import kotlin.concurrent.thread

/** Inicio, Actividad y Ajustes, más la explicación de primera vez y la del permiso de pop-up. */
class MainActivity : ComponentActivity() {

    private var tab by mutableIntStateOf(0)
    private var version by mutableIntStateOf(0)      // al cambiar, la pantalla vuelve a leer el estado
    private var welcome by mutableStateOf(false)
    private var askPopups by mutableStateOf(false)
    private var detail by mutableStateOf<ActivityItem?>(null)
    private var detailLists by mutableStateOf<List<String>?>(null)      // null mientras se busca
    private var showLists by mutableStateOf(false)
    private var summaries by mutableStateOf<List<ListSummary>?>(null)
    private var search by mutableStateOf<SearchState>(SearchState.Idle)
    private var confirmDelete by mutableStateOf(false)
    private var updating by mutableStateOf(false)
    private var updateFailed by mutableStateOf(false)

    private val vpnConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) startShield()
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh()
    }
    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { image ->
        if (image != null) review(image)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        welcome = !prefs().getBoolean(SEEN_WELCOME, false)
        if (intent.getBooleanExtra(EXTRA_ACTIVITY, false)) tab = 1
        setContent { EscudoTheme { App() } }
        if (!welcome) requestNotifications()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_ACTIVITY, false)) tab = 1
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    @Composable
    private fun App() {
        if (welcome) {
            ExplainScreen(
                title = "Antes de activar",
                paragraphs = listOf(
                    "Android pedirá permiso de VPN" to
                        "SaveOs lo usa solo para ver a qué sitios se conecta el teléfono. El resto de tu tráfico no pasa por la app.",
                    "Tu historial no sale del teléfono" to
                        "La consulta de cada sitio permitido se envía cifrada a Cloudflare para poder abrirlo.",
                    "No lo detecta todo" to "Revisa siempre el nombre del beneficiario antes de pagar.",
                ),
                primary = "Activar protección",
                onPrimary = { finishWelcome(); toggle() },
                secondary = "Ahora no",
                onSecondary = { finishWelcome(); requestNotifications() },
            )
            return
        }
        if (askPopups) {
            ExplainScreen(
                title = "¿Quieres alertas en pantalla?",
                paragraphs = listOf(
                    "" to "SaveOs puede mostrar una ventana encima de lo que estés usando cuando bloquee un sitio peligroso.",
                    "" to "Android pide el permiso \"Mostrar sobre otras apps\". SaveOs no lee lo que hay en tu pantalla con él.",
                    "" to "Algunas apps de banco pueden quejarse de este permiso. Si ocurre, quítalo y seguirás recibiendo la notificación.",
                ),
                primary = "Abrir el permiso",
                onPrimary = { askPopups = false; openPopupPermission() },
                secondary = "Solo notificaciones",
                onSecondary = { askPopups = false },
            )
            return
        }
        if (showLists) {
            BackHandler { showLists = false }
            ListsScreen(
                summaries, search,
                total = ShieldVpnService.loadedEntries,
                onSearch = ::searchDomain,
                onOpenSource = { open(Intent(Intent.ACTION_VIEW, Uri.parse(it))) },
                onBack = { showLists = false },
            )
            return
        }
        Scaffold(
            bottomBar = {
                NavigationBar {
                    val tabs = listOf(
                        "Inicio" to R.drawable.ic_inicio,
                        "Actividad" to R.drawable.ic_actividad,
                        "Ajustes" to R.drawable.ic_ajustes,
                    )
                    tabs.forEachIndexed { index, (label, icon) ->
                        NavigationBarItem(
                            selected = tab == index,
                            onClick = { tab = index; refresh() },
                            icon = { Icon(painterResource(icon), contentDescription = null) },
                            label = { Text(label) },
                        )
                    }
                }
            },
        ) { padding ->
            Box(Modifier.padding(padding)) { Tab() }
        }
        Dialogs()
    }

    @Composable
    private fun Tab() {
        // Leer [version] aquí suscribe esta función: al cambiar, vuelve a consultar historial y ajustes.
        // (Pasarlo como parámetro sin usar no sirve: Compose los ignora y no redibuja.)
        @Suppress("UNUSED_VARIABLE")
        val refreshed = version
        when (tab) {
            0 -> HomeScreen(
                homeState(),
                onToggle = ::toggle,
                onScanQr = { startActivity(Intent(this, ScanActivity::class.java)) },
                onCheckQr = { imagePicker.launch("image/*") },
                onNetworkSettings = { open(Intent(Settings.ACTION_WIRELESS_SETTINGS)) },
            )
            1 -> ActivityScreen(
                activityItems(), exceptionItems(),
                onOpen = ::openDetail,
                onRemove = { host ->
                    Exceptions.remove(this, host)
                    BlockNotifier.dismiss(this, host)
                    refresh()
                },
                onClear = { BlockHistory.get(this).clear(); refresh() },
            )
            else -> SettingsScreen(
                settingsState(),
                onUpdateLists = ::updateLists,
                onPopups = { if (Settings.canDrawOverlays(this)) openPopupPermission() else askPopups = true },
                onTestPopup = ::testPopup,
                onViewLists = ::openLists,
                onVpnSettings = { open(Intent(Settings.ACTION_VPN_SETTINGS)) },
                onDeleteData = { confirmDelete = true },
            )
        }
    }

    @Composable
    private fun Dialogs() {
        detail?.let { item ->
            DetailDialog(
                item, detailLists,
                onAllowTemporary = { allow(item.host, System.currentTimeMillis() + BlockNotifier.TEMPORARY_MS) },
                onAllowAlways = { allow(item.host, AllowList.FOREVER) },
                onClose = { detail = null },
            )
        }
        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text("¿Borrar tus datos?") },
                text = { Text("Se eliminan el historial y los sitios que permitiste.") },
                confirmButton = {
                    TextButton(onClick = {
                        BlockHistory.get(this).clear()
                        Exceptions.get(this).active(System.currentTimeMillis()).keys.toList()
                            .forEach { Exceptions.remove(this, it) }
                        confirmDelete = false
                        refresh()
                    }) { Text("Borrar") }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
            )
        }
    }

    private fun homeState(): HomeState {
        val protection = when {
            ShieldVpnService.isConnecting -> Protection.STARTING
            !ShieldVpnService.isRunning -> Protection.OFF
            usesStrictPrivateDns() -> Protection.BROKEN
            else -> Protection.ON
        }
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val updatedAt = ListRepository.updatedAt(this)
        val lists = when {
            updatedAt == 0L -> "Nunca"
            DateUtils.isToday(updatedAt) -> "Hoy"
            else -> DateUtils.formatDateTime(this, updatedAt, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
        }
        return HomeState(
            protection,
            BlockHistory.get(this).blockedSince(startOfDay),
            lists,
            notificationsOff = !getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
        )
    }

    private fun activityItems(): List<ActivityItem> {
        val dates = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        return BlockHistory.get(this).recent(50).map {
            val kind = if (it.blocked) "Bloqueado" else "Sospechoso"
            ActivityItem(
                host = it.host,
                label = "$kind · ${dates.format(Date(it.lastTime))} · veces: ${it.times}",
                blocked = it.blocked,
                reason = it.reason ?: "Motivo no registrado: este aviso es anterior a esta versión.",
                firstSeen = dates.format(Date(it.firstTime)),
                lastSeen = dates.format(Date(it.lastTime)),
                times = it.times,
            )
        }
    }

    private fun exceptionItems(): List<ExceptionItem> {
        val dates = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        return Exceptions.get(this).active(System.currentTimeMillis()).map { (host, until) ->
            ExceptionItem(host, if (until == AllowList.FOREVER) "Siempre" else "Hasta ${dates.format(Date(until))}")
        }
    }

    private fun settingsState(): SettingsState {
        val updatedAt = ListRepository.updatedAt(this)
        val date = if (updatedAt == 0L) "nunca" else DateFormat.getDateTimeInstance().format(Date(updatedAt))
        val count = ShieldVpnService.loadedEntries
        var detail = "Actualizadas: $date. Se renuevan solas con Wi-Fi."
        if (count > 0) detail += "\nDominios en la lista: $count"
        if (updateFailed) detail += "\nLa última actualización falló. Revisa la conexión."
        return SettingsState(detail, updating, Settings.canDrawOverlays(this))
    }

    private fun toggle() {
        if (ShieldVpnService.isConnecting) return
        if (ShieldVpnService.isRunning) {
            startService(serviceIntent().setAction(ShieldVpnService.ACTION_STOP))
            return
        }
        val consent = VpnService.prepare(this)
        if (consent != null) vpnConsent.launch(consent) else startShield()
    }

    private fun startShield() {
        startForegroundService(serviceIntent())
        requestNotifications()
    }

    private fun serviceIntent() = Intent(this, ShieldVpnService::class.java)

    private fun updateLists() {
        updating = true
        val context = applicationContext
        thread(name = "escudo-manual") {
            val ok = ListRepository.update(context)
            ShieldVpnService.reloadLists(context)
            runOnUiThread {
                updating = false
                updateFailed = !ok
                refresh()
            }
        }
    }

    private fun allow(host: String, until: Long) {
        Exceptions.allow(this, host, until)
        BlockNotifier.dismiss(this, host)
        detail = null
        refresh()
    }

    private fun openDetail(item: ActivityItem) {
        detail = item
        detailLists = null
        val context = applicationContext
        thread(name = "escudo-detalle") {
            val lists = ListRepository.listsContaining(context, item.host)
            runOnUiThread { if (detail?.host == item.host) detailLists = lists }
        }
    }

    private fun openLists() {
        showLists = true
        search = SearchState.Idle
        summaries = null
        val context = applicationContext
        thread(name = "escudo-resumen") {
            val result = ListRepository.summaries(context)
            runOnUiThread { summaries = result }
        }
    }

    private fun searchDomain(input: String) {
        val host = ListSearch.hostFrom(input)
        if (host == null) {
            search = SearchState.Invalid
            return
        }
        search = SearchState.Searching
        val context = applicationContext
        thread(name = "escudo-busqueda") {
            val lists = ListRepository.listsContaining(context, host)
            val decision = Detector(ListRepository.load(context), Exceptions.get(context)).evaluate(host)
            runOnUiThread { search = SearchState.Done(host, decision.verdict, decision.reason, lists) }
        }
    }

    private fun review(image: Uri) {
        startActivity(
            Intent(this, CheckActivity::class.java)
                .putExtra(Intent.EXTRA_STREAM, image)
                .setData(image)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    /** Muestra el pop-up sin depender de un bloqueo real, para saber si el teléfono lo permite. */
    private fun testPopup() {
        if (!Settings.canDrawOverlays(this)) {
            toast("Falta el permiso \"Mostrar sobre otras apps\".")
            return
        }
        OverlayAlert.show(
            this,
            Decision("prueba.example", Verdict.BLOCK, "Esto es solo una prueba"),
            onAllow = {},
            onFailure = { toast("Este teléfono no dejó mostrar la ventana.") },
        )
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()

    private fun openPopupPermission() =
        open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun finishWelcome() {
        prefs().edit().putBoolean(SEEN_WELCOME, true).apply()
        welcome = false
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun refresh() {
        version++
    }

    private fun usesStrictPrivateDns(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val connectivity = getSystemService(ConnectivityManager::class.java)
        return connectivity.getLinkProperties(connectivity.activeNetwork)?.privateDnsServerName != null
    }

    private fun prefs() = getSharedPreferences("interfaz", Context.MODE_PRIVATE)

    companion object {
        const val EXTRA_ACTIVITY = "dev.escudo.app.ACTIVIDAD"
        private const val SEEN_WELCOME = "bienvenida_vista"
    }
}
