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

/** Pantalla mínima: pedir consentimiento, activar/desactivar y avisar de lo que anula el filtro. */
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var toggle: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { textSize = 18f }
        toggle = Button(this).apply { setOnClickListener { onToggle() } }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(48, 48, 48, 48)
            addView(status)
            addView(toggle)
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
    }

    private fun refresh() {
        val active = ShieldVpnService.isRunning
        val warning = if (usesStrictPrivateDns()) {
            "\n\nAviso: tienes \"DNS privado\" con un proveedor fijo. Así el filtro no funciona; " +
                "ponlo en Automático o Desactivado."
        } else {
            ""
        }
        status.text = (if (active) "Protección activa" else "Protección desactivada") + warning
        toggle.text = if (active) "Desactivar" else "Activar"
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
