package dev.escudo.app

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.escudo.app.ui.Analyzing
import dev.escudo.app.ui.CheckKind
import dev.escudo.app.ui.CheckResult
import dev.escudo.app.ui.CheckResultScreen
import dev.escudo.app.ui.EscudoTheme
import dev.escudo.core.Detector
import dev.escudo.core.QrContent
import dev.escudo.core.QrReader
import dev.escudo.core.Verdict
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Revisa un QR (imagen) o un enlace recibido con "Compartir con…". Nunca abre nada por sí sola y no
 * guarda el contenido.
 */
class CheckActivity : ComponentActivity() {

    private var result by mutableStateOf<CheckResult?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            EscudoTheme {
                val current = result
                if (current == null) {
                    Analyzing()
                } else {
                    CheckResultScreen(current, onOpen = ::open, onMismatch = ::mismatch, onClose = { finish() })
                }
            }
        }

        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        val image = sharedImage()
        thread(name = "escudo-revision") {
            val analyzed = try {
                analyze(sharedText, image)
            } catch (e: Exception) {
                // El contenido viene de otra app: cualquier fallo se informa, no se cierra la pantalla.
                Log.w("SaveOs", "No se pudo analizar lo compartido", e)
                failure("No se pudo analizar", "Prueba con una captura más nítida del código.")
            } catch (e: OutOfMemoryError) {
                failure("No se pudo analizar", "La imagen es demasiado grande.")
            }
            runOnUiThread { result = analyzed }
        }
    }

    @Suppress("DEPRECATION")
    private fun sharedImage(): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    private fun failure(title: String, subtitle: String) = CheckResult(CheckKind.UNKNOWN, title, subtitle)

    private fun analyze(text: String?, image: Uri?): CheckResult {
        if (image != null) {
            val decoded = decode(image) ?: return failure(
                "No encontré un código QR", "Recorta la imagen para que el código se vea completo y nítido."
            )
            return describe(QrContent.parse(decoded), decoded)
        }
        if (text.isNullOrBlank()) return failure("No hay nada que revisar", "Comparte una imagen con un QR o un enlace.")
        return describe(QrContent.findLink(text) ?: QrContent.parse(text), text)
    }

    private fun decode(uri: Uri): String? {
        // Solo "content": una ruta de archivo podría apuntar a datos privados de la propia app.
        if (uri.scheme != "content") throw IOException("Origen no admitido")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("No es una imagen")
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return QrReader.decode(bitmap.width, bitmap.height, pixels)
    }

    private fun describe(qr: QrContent, raw: String): CheckResult = when (qr) {
        is QrContent.Link -> describeLink(qr, raw)
        is QrContent.Payment -> if (qr.intact) {
            val place = listOfNotNull(qr.city, qr.country).joinToString(", ")
            val amount = qr.amount?.let { "$it ${qr.currency.orEmpty()}" } ?: "lo eliges tú"
            CheckResult(
                CheckKind.PAYMENT,
                "¿A quién vas a pagar?",
                "Confirma que el nombre sea el correcto.",
                label = "Beneficiario según el QR",
                highlight = qr.merchant ?: "No indicado",
                body = "$place\nMonto: $amount\n\n" +
                    "SaveOs no puede saber si esa cuenta es de quien dice ser. Compara el nombre con la persona o el comercio.",
                raw = raw,
            )
        } else {
            CheckResult(CheckKind.DANGER, "No pagues", "Este QR de pago está dañado o fue alterado.", raw = raw)
        }
        is QrContent.Other -> CheckResult(
            CheckKind.UNKNOWN,
            "No se puede verificar",
            "SaveOs no entiende el contenido de este QR (puede estar cifrado).",
            body = "Si es un cobro, ábrelo en la app de tu banco y revisa el beneficiario y el monto antes de confirmar. " +
                "Si el QR está en un local, mira que no haya otro adhesivo encima.",
            raw = raw,
        )
    }

    private fun describeLink(link: QrContent.Link, raw: String): CheckResult {
        val decision = Detector(ListRepository.load(this), Exceptions.get(this)).evaluate(link.host)
        val kind = when {
            decision.verdict == Verdict.BLOCK -> CheckKind.DANGER
            decision.verdict == Verdict.SUSPICIOUS || link.warnings.isNotEmpty() -> CheckKind.CAUTION
            else -> CheckKind.NEUTRAL
        }
        val (title, subtitle) = when (kind) {
            CheckKind.DANGER -> "No lo abras" to "Este enlace parece una estafa."
            CheckKind.CAUTION -> "Ten cuidado" to "No ingreses claves ni datos."
            else -> "No encontramos amenazas conocidas" to "Eso no garantiza que sea legítimo."
        }
        return CheckResult(
            kind, title, subtitle,
            label = "Te llevaría a",
            highlight = link.host,
            body = (listOf(decision.reason + ".") + link.warnings).joinToString("\n"),
            openUrl = link.url.takeIf { kind != CheckKind.DANGER },
            raw = raw,
        )
    }

    private fun mismatch() {
        AlertDialog.Builder(this)
            .setTitle("No pagues")
            .setMessage(
                "Si el nombre no es el de quien quieres pagar, no confirmes el pago. Avisa al comercio: " +
                    "puede que hayan pegado otro QR encima del suyo."
            )
            .setPositiveButton("Entendido") { _, _ -> finish() }
            .show()
    }

    private fun open(url: String) {
        // El esquema se normaliza: Android distingue mayúsculas al buscar qué app abre el enlace.
        val uri = Uri.parse(url).normalizeScheme()
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "No hay una app para abrir el enlace.", Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val MAX_SIDE = 2048
    }
}
