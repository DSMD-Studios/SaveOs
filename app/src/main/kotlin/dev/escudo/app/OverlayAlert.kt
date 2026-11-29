package dev.escudo.app

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import dev.escudo.core.Decision
import dev.escudo.core.Verdict

/**
 * Pop-up de bloqueo o sospecha encima de otras apps. Solo con el permiso concedido, con la pantalla encendida y
 * desbloqueada, y de uno en uno.
 */
object OverlayAlert {
    private const val AUTO_DISMISS_MS = 60_000L

    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var shownHost: String? = null
    private var shownView: View? = null

    fun canShow(context: Context): Boolean {
        val reason = when {
            !Settings.canDrawOverlays(context) -> "sin permiso para mostrar sobre otras apps"
            !context.getSystemService(PowerManager::class.java).isInteractive -> "pantalla apagada"
            context.getSystemService(KeyguardManager::class.java).isKeyguardLocked -> "teléfono bloqueado"
            shownHost != null -> "ya hay un pop-up en pantalla"
            else -> return true
        }
        Log.i("SaveOs", "Sin pop-up: $reason")
        return false
    }

    /** @param onFailure se llama si Android no permite mostrar la ventana. */
    fun show(context: Context, decision: Decision, onAllow: () -> Unit, onFailure: () -> Unit) {
        val app = context.applicationContext
        main.post {
            if (shownView != null) return@post onFailure()
            val view = build(app, decision, onAllow)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT,
            )
            try {
                app.getSystemService(WindowManager::class.java).addView(view, params)
            } catch (e: RuntimeException) {
                Log.w("SaveOs", "No se pudo mostrar el pop-up", e)
                return@post onFailure()
            }
            shownView = view
            shownHost = decision.host
            main.postDelayed({ if (shownView === view) close(app) }, AUTO_DISMISS_MS)
        }
    }

    fun dismiss(context: Context, host: String) {
        val app = context.applicationContext
        main.post { if (shownHost == host) close(app) }
    }

    private fun close(context: Context) {
        try {
            shownView?.let { context.getSystemService(WindowManager::class.java).removeView(it) }
        } catch (e: IllegalArgumentException) {
            Log.w("SaveOs", "El pop-up ya no estaba en pantalla", e)
        }
        shownView = null
        shownHost = null
    }

    private fun build(context: Context, decision: Decision, onAllow: () -> Unit): View {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        fun text(label: String, size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
            text = label
            textSize = size
            gravity = Gravity.CENTER
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(6), 0, dp(6))
        }
        fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
        fun button(label: String, background: Int, color: Int, onClick: () -> Unit) = Button(context).apply {
            text = label
            isAllCaps = false
            textSize = 16f
            setTextColor(color)
            this.background = rounded(background, 28)
            stateListAnimator = null
            setOnClickListener { onClick() }
        }

        val ink = Color.parseColor("#12202E")
        val muted = Color.parseColor("#46586A")
        val blocked = decision.verdict == Verdict.BLOCK
        val headerColor = Color.parseColor(if (blocked) "#B3261E" else "#FFD66B")
        val onHeader = if (blocked) Color.WHITE else Color.parseColor("#2E1E00")
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
            background = GradientDrawable().apply {
                setColor(headerColor)
                val r = dp(28).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
            val title = if (blocked) "Bloqueamos un sitio peligroso" else "Ten cuidado con este sitio"
            addView(text(title, 24f, onHeader, bold = true))
        }
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(16))
            addView(text(decision.host, 18f, ink, bold = true))
            val advice = if (blocked) "Si llegaste por un QR o un mensaje, no confíes en él." else "No ingreses claves ni códigos."
            addView(text("${decision.reason}. $advice", 15f, muted))
            addView(button("Entendido", Color.parseColor("#14508C"), Color.WHITE) { close(context) })
            addView(button(if (blocked) "Permitir 10 minutos" else "Es de confianza", Color.TRANSPARENT, muted) {
                onAllow()
                close(context)
            })
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, 28)
            addView(header)
            addView(body)
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
            setBackgroundColor(Color.parseColor("#B3000000"))
            addView(card)
        }
    }
}
