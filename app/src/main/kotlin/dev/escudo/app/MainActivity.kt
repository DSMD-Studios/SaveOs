package dev.escudo.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.text.DateFormat
import java.util.Date
import kotlin.concurrent.thread

/** Pantalla mínima: pedir consentimiento, activar/desactivar y avisar de lo que anula el filtro. */
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button
    private lateinit var update: Button
    private var updating = false
    private var updateFailed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { textSize = 18f }
        toggle = Button(this).apply { setOnClickListener { onToggle() } }
        update = Button(this).apply { setOnClickListener { onUpdateLists() } }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(48, 48, 48, 48)
            addView(status)
            addView(toggle)
            addView(update)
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
        val warning = if (usesStrictPrivateDns()) {
            "\n\nAviso: tienes \"DNS privado\" con un proveedor fijo. Así el filtro no funciona; " +
                "ponlo en Automático o Desactivado."
        } else {
            ""
        }
        status.text = (if (active) "Protección activa" else "Protección desactivada") + listStatus() + warning
        update.text = if (updating) "Actualizando..." else "Actualizar listas"
        update.isEnabled = !updating
        toggle.text = if (active) "Desactivar" else "Activar"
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
