package dev.escudo.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import dev.escudo.core.AllowList
import java.text.DateFormat
import java.util.Date
import kotlin.concurrent.thread

/** Pantalla única: estado, activar/desactivar, listas, historial de bloqueos y excepciones. */
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var update: Button
    private lateinit var records: LinearLayout
    private var updating = false
    private var updateFailed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { textSize = 18f }
        toggle = Button(this).apply { setOnClickListener { onToggle() } }
        update = Button(this).apply { setOnClickListener { onUpdateLists() } }
        records = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
            addView(status)
            addView(toggle)
            addView(update)
            addView(records)
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(content)
        })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun onToggle() {
        if (ShieldVpnService.isRunning) {
            startService(serviceIntent().setAction(ShieldVpnService.ACTION_STOP))
            refreshSoon()
            return
        }
        val consent = VpnService.prepare(this)
        if (consent != null) startActivityForResult(consent, REQUEST_VPN) else startShield()
    }

    private fun onUpdateLists() {
        updating = true
        refresh()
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

    @Deprecated("Suficiente sin dependencias de AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_VPN && resultCode == RESULT_OK) startShield()
    }

    private fun startShield() {
        startForegroundService(serviceIntent())
        refreshSoon()
    }

    private fun serviceIntent() = Intent(this, ShieldVpnService::class.java)

    private fun refreshSoon() {
        status.postDelayed(::refresh, 800)
        status.postDelayed(::refresh, 8000)
    }

    private fun refresh() {
        val active = ShieldVpnService.isRunning
        var warnings = ""
        if (usesStrictPrivateDns()) {
            warnings += "\n\nAviso: tienes \"DNS privado\" con un proveedor fijo. Así el filtro no funciona; " +
                "ponlo en Automático o Desactivado."
        }
        if (!getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
            warnings += "\n\nAviso: las notificaciones están desactivadas; no verás los bloqueos."
        }
        status.text = (if (active) "Protección activa" else "Protección desactivada") + listStatus() + warnings
        update.text = if (updating) "Actualizando..." else "Actualizar listas"
        update.isEnabled = !updating
        toggle.text = if (active) "Desactivar" else "Activar"
        showRecords()
    }

    private fun showRecords() {
        records.removeAllViews()
        val now = System.currentTimeMillis()
        val dates = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)

        val exceptions = Exceptions.get(this).active(now)
        if (exceptions.isNotEmpty()) {
            records.addView(title("Excepciones (toca para quitar)"))
            for ((host, until) in exceptions) {
                val detail = if (until == AllowList.FOREVER) "siempre" else "hasta ${dates.format(Date(until))}"
                records.addView(row("$host\n$detail") { confirmRemove(host) })
            }
        }

        val blocked = BlockHistory.get(this).recent(50)
        records.addView(title("Avisos recientes" + if (blocked.isEmpty()) ": ninguno" else " (toca para permitir)"))
        for (entry in blocked) {
            val kind = if (entry.blocked) "Bloqueado" else "Sospechoso"
            val detail = "$kind · ${dates.format(Date(entry.lastTime))} · veces: ${entry.times}"
            records.addView(row("${entry.host}\n$detail") { confirmAllow(entry.host) })
        }
        if (blocked.isNotEmpty()) {
            records.addView(Button(this).apply {
                text = "Borrar historial"
                setOnClickListener {
                    BlockHistory.get(this@MainActivity).clear()
                    refresh()
                }
            })
        }
    }

    private fun title(label: String) = TextView(this).apply {
        text = label
        textSize = 16f
        setPadding(0, 48, 0, 16)
    }

    private fun row(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 14f
        setPadding(0, 20, 0, 20)
        setOnClickListener { onClick() }
    }

    private fun confirmAllow(host: String) {
        AlertDialog.Builder(this)
            .setTitle("¿Permitir este sitio?")
            .setMessage("$host\n\nEscudo lo marcó como peligroso o sospechoso. Permítelo solo si sabes que es legítimo.")
            .setPositiveButton("10 minutos") { _, _ ->
                allow(host, System.currentTimeMillis() + BlockNotifier.TEMPORARY_MS)
            }
            .setNeutralButton("Siempre") { _, _ -> allow(host, AllowList.FOREVER) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun allow(host: String, until: Long) {
        Exceptions.allow(this, host, until)
        BlockNotifier.dismiss(this, host)
        refresh()
    }

    private fun confirmRemove(host: String) {
        AlertDialog.Builder(this)
            .setTitle("¿Quitar la excepción?")
            .setMessage(host)
            .setPositiveButton("Quitar") { _, _ ->
                Exceptions.remove(this, host)
                BlockNotifier.dismiss(this, host)
                refresh()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun listStatus(): String {
        val updatedAt = ListRepository.updatedAt(this)
        val date = if (updatedAt == 0L) "nunca" else DateFormat.getDateTimeInstance().format(Date(updatedAt))
        val count = ShieldVpnService.loadedEntries
        val loaded = if (count > 0) "\nDominios en la lista: $count" else ""
        val failed = if (updateFailed) "\nLa última actualización falló. Revisa la conexión." else ""
        return "\nListas actualizadas: $date$loaded$failed"
    }

    private fun usesStrictPrivateDns(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val connectivity = getSystemService(ConnectivityManager::class.java)
        return connectivity.getLinkProperties(connectivity.activeNetwork)?.privateDnsServerName != null
    }

    private companion object {
        const val REQUEST_VPN = 1
    }
}
