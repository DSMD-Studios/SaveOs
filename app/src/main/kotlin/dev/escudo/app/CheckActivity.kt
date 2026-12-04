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
import android.text.InputFilter
import android.widget.EditText
import android.widget.FrameLayout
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
import dev.escudo.core.Impersonation
import dev.escudo.core.QrContent
import dev.escudo.core.QrFingerprint
import dev.escudo.core.QrReader
import dev.escudo.core.TrustedQrs
import dev.escudo.core.Verdict
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Revisa un QR (imagen) o un enlace recibido con "Compartir con…". Nunca abre nada por sí sola y no
 * guarda el contenido.
 */
class CheckActivity : ComponentActivity() {

    private var result by mutableStateOf<CheckResult?>(null)

    // Las listas son grandes: se leen una sola vez y solo si hace falta mirar algún enlace.
    private val detector by lazy { Detector(ListRepository.load(this), Exceptions.get(this)) }

    /** Lo último que se revisó, para volver a dibujar el resultado tras guardar o quitar un QR. */
    private class Pending(val fingerprint: String, val merchant: String?)

    @Volatile
    private var pending: Pending? = null

    @Volatile
    private var lastQr: QrContent? = null

    @Volatile
    private var lastRaw: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            EscudoTheme {
                val current = result
                if (current == null) {
                    Analyzing()
                } else {
                    CheckResultScreen(
                        current, onOpen = ::open, onMismatch = ::mismatch, onClose = { finish() },
                        onSave = ::save, onForget = ::forget,
                    )
                }
            }
        }

        val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
        val image = sharedImage()
        val scanned = intent.getStringExtra(EXTRA_QR_TEXT)?.take(MAX_QR_CHARS)
        thread(name = "escudo-revision") {
            val analyzed = try {
                if (!scanned.isNullOrBlank()) describe(QrContent.parse(scanned), scanned) else analyze(sharedText, image)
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

    private fun describe(qr: QrContent, raw: String): CheckResult {
        lastQr = qr
        lastRaw = raw
        pending = null
        return withTrust(render(qr, raw), qr, raw)
    }

    /** Compara un QR de pago con los que el usuario guardó como confiables. */
    private fun withTrust(base: CheckResult, qr: QrContent, raw: String): CheckResult {
        if (base.kind != CheckKind.PAYMENT) return base
        val fingerprint = QrFingerprint.of(qr, raw) ?: return base
        val merchant = (qr as? QrContent.Payment)?.merchant
        pending = Pending(fingerprint, merchant)
        return when (val match = TrustedQrStore.get(this).check(fingerprint, merchant)) {
            is TrustedQrs.Match.Same -> base.copy(
                body = base.body + "\n\nEs el QR que guardaste como «${match.label}».",
                canForget = true,
            )
            is TrustedQrs.Match.SameNameOtherAccount -> CheckResult(
                CheckKind.DANGER,
                "No pagues",
                "Tiene el mismo nombre que «${match.label}», pero cobra con otra cuenta.",
                body = "Puede ser un QR pegado encima del original. No pagues hasta confirmar con el comercio o la persona.",
                raw = raw,
            )
            is TrustedQrs.Match.Unknown -> {
                val note = when {
                    qr is QrContent.Opaque && match.saved > 0 ->
                        "No es ninguno de tus QR guardados. Si el emisor lo renovó, guarda el nuevo; " +
                            "si no, puede ser otro QR pegado encima."
                    match.saved > 0 -> "No es ninguno de tus QR guardados."
                    else -> "Puedes guardarlo para detectar si alguien lo cambia por otro."
                }
                base.copy(body = base.body + "\n\n" + note, canSave = true)
            }
        }
    }

    private fun save() {
        val info = pending ?: return
        val input = EditText(this).apply {
            hint = "Por ejemplo: Tienda de la esquina"
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(TrustedQrs.MAX_LABEL))
            setText(info.merchant.orEmpty())
            setSelection(text.length)
        }
        val margin = (20 * resources.displayMetrics.density).toInt()
        AlertDialog.Builder(this)
            .setTitle("Guardar este QR")
            .setMessage("Ponle un nombre. En tu teléfono solo se guarda una huella del QR; si alguien lo cambia, te avisaremos.")
            .setView(FrameLayout(this).apply {
                setPadding(margin, 0, margin, 0)
                addView(input)
            })
            .setPositiveButton("Guardar") { _, _ ->
                val entry = TrustedQrs.Entry(info.fingerprint, input.text.toString(), info.merchant)
                if (TrustedQrStore.add(this, entry)) {
                    refresh()
                } else {
                    Toast.makeText(
                        this, "Escribe un nombre. Tampoco se pueden guardar más de ${TrustedQrs.MAX_ENTRIES} QR.",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun forget() {
        val info = pending ?: return
        AlertDialog.Builder(this)
            .setTitle("Quitar de tus QR guardados")
            .setMessage("Ya no se avisará si cambian este QR.")
            .setPositiveButton("Quitar") { _, _ ->
                TrustedQrStore.remove(this, info.fingerprint)
                refresh()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Vuelve a revisar lo último, ya con lo guardado o quitado. */
    private fun refresh() {
        val qr = lastQr ?: return
        val raw = lastRaw
        thread(name = "escudo-revision") {
            val updated = describe(qr, raw)
            runOnUiThread { result = updated }
        }
    }

    private fun render(qr: QrContent, raw: String): CheckResult = when (qr) {
        is QrContent.Link -> describeLink(qr, raw)
        is QrContent.Payment -> describePayment(qr, raw)
        is QrContent.Opaque -> CheckResult(
            CheckKind.PAYMENT,
            "QR de pago con formato propio",
            "SaveOs no puede leer a quién le pagarías.",
            label = "Tiene la misma forma que los QR de Yape",
            body = "Este tipo de QR va firmado o cifrado: no se puede ver el nombre ni el monto desde aquí, " +
                "y tampoco se puede alterar sin que la app de pago lo rechace.\n\n" +
                "Lo que sí puede pasar es que alguien pegue su propio QR encima del tuyo. Al pagar, " +
                "compara el nombre que muestra tu app con la persona o el comercio.",
            raw = raw,
        )
        is QrContent.Action -> describeAction(qr, raw)
        is QrContent.Other -> if (qr.links.isNotEmpty()) {
            describeLink(worst(qr.links), raw, intro = "Este QR trae texto con un enlace; revisamos el enlace.")
        } else {
            CheckResult(
                CheckKind.UNKNOWN,
                "No se puede verificar",
                "SaveOs no entiende el contenido de este QR (puede estar cifrado).",
                body = "Si es un cobro, ábrelo en la app de tu banco y revisa el beneficiario y el monto antes de confirmar. " +
                    "Si el QR está en un local, mira que no haya otro adhesivo encima.",
                raw = raw,
            )
        }
    }

    private fun describePayment(payment: QrContent.Payment, raw: String): CheckResult {
        if (!payment.intact) {
            return CheckResult(CheckKind.DANGER, "No pagues", "Este QR de pago está dañado o fue alterado.", raw = raw)
        }
        val hidden = payment.links.takeIf { it.isNotEmpty() }?.let { worst(it) }
        // Un enlace del dominio oficial de una entidad conocida no preocupa; cualquier otro, sí.
        val worrying = hidden != null && (!Impersonation().isOfficial(hidden.host) || hidden.warnings.isNotEmpty())
        if (hidden != null && worrying) {
            return describeLink(
                hidden, raw, forceCaution = true,
                intro = "Este QR de pago lleva un enlace escondido. Un QR de pago normal casi nunca lo lleva.",
            )
        }
        val place = listOfNotNull(payment.city, payment.country).joinToString(", ")
        val amount = payment.amount?.let { "$it ${payment.currency.orEmpty()}" } ?: "lo eliges tú"
        return CheckResult(
            CheckKind.PAYMENT,
            "¿A quién vas a pagar?",
            "Confirma que el nombre sea el correcto.",
            label = "Beneficiario según el QR",
            highlight = payment.merchant ?: "No indicado",
            body = "$place\nMonto: $amount\n\n" +
                "SaveOs no puede saber si esa cuenta es de quien dice ser. Compara el nombre con la persona o el comercio.",
            raw = raw,
        )
    }

    private fun describeAction(action: QrContent.Action, raw: String): CheckResult {
        val kind = when (action.severity) {
            QrContent.Severity.DANGER -> CheckKind.DANGER
            QrContent.Severity.CAUTION -> CheckKind.CAUTION
            QrContent.Severity.INFO -> CheckKind.NEUTRAL
        }
        val (title, subtitle) = when (kind) {
            CheckKind.DANGER -> "No lo uses" to "Este QR no es un pago ni una página web."
            CheckKind.CAUTION -> "Ten cuidado" to "Este QR le pide algo al teléfono."
            else -> "Solo es información" to "No pide nada peligroso."
        }
        val linkNote = action.links.takeIf { it.isNotEmpty() }?.let { links ->
            val link = worst(links)
            "\n\nContiene un enlace a ${link.host}: " + detector.evaluate(link.host).reason + "."
        }.orEmpty()
        return CheckResult(
            kind, title, subtitle,
            label = "Este QR haría que el teléfono",
            highlight = action.title,
            body = action.detail + linkNote + "\n\nSaveOs no ejecuta nada: solo te lo muestra.",
            raw = raw,
        )
    }

    /** El enlace más preocupante de la lista: bloqueado, luego sospechoso, luego con trucos visibles. */
    private fun worst(links: List<QrContent.Link>): QrContent.Link = links.maxBy { link ->
        when {
            detector.evaluate(link.host).verdict == Verdict.BLOCK -> 3
            detector.evaluate(link.host).verdict == Verdict.SUSPICIOUS -> 2
            link.warnings.isNotEmpty() -> 1
            else -> 0
        }
    }

    private fun describeLink(
        link: QrContent.Link,
        raw: String,
        intro: String? = null,
        forceCaution: Boolean = false,
    ): CheckResult {
        val decision = detector.evaluate(link.host)
        val kind = when {
            decision.verdict == Verdict.BLOCK -> CheckKind.DANGER
            decision.verdict == Verdict.SUSPICIOUS || link.warnings.isNotEmpty() || forceCaution -> CheckKind.CAUTION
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
            body = (listOfNotNull(intro) + listOf(decision.reason + ".") + link.warnings).joinToString("\n"),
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

    companion object {
        /** Texto ya leído por el escáner en vivo ([ScanActivity]); se revisa tal cual, sin buscar enlaces aparte. */
        const val EXTRA_QR_TEXT = "dev.escudo.app.QR_TEXT"

        private const val MAX_SIDE = 2048
        private const val MAX_QR_CHARS = 8000
    }
}
