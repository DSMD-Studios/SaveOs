package dev.escudo.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import dev.escudo.app.ui.EscudoTheme
import dev.escudo.app.ui.ScanScreen
import dev.escudo.core.QrReader
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Escáner en vivo. Lee el QR con la cámara, sin guardar imágenes, y se lo pasa a [CheckActivity] para que lo
 * revise igual que uno compartido. Nunca abre nada por sí sola.
 */
class ScanActivity : ComponentActivity() {

    private var cameraGranted by mutableStateOf(false)
    private var hasTorch by mutableStateOf(false)
    private var torchOn by mutableStateOf(false)
    private var camera: Camera? = null
    private lateinit var preview: PreviewView
    private lateinit var analysisExecutor: ExecutorService
    private val found = AtomicBoolean(false)

    private val cameraPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraGranted = granted
        if (granted) startCamera()
    }

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { image ->
        if (image != null) review(image)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        preview = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        analysisExecutor = Executors.newSingleThreadExecutor()
        cameraGranted = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        setContent {
            EscudoTheme {
                ScanScreen(
                    preview = preview,
                    cameraGranted = cameraGranted,
                    hasTorch = hasTorch,
                    torchOn = torchOn,
                    onToggleTorch = ::toggleTorch,
                    onTapFocus = ::focusAt,
                    onRequestCamera = { cameraPermission.launch(Manifest.permission.CAMERA) },
                    onGallery = { imagePicker.launch("image/*") },
                    onClose = { finish() },
                )
            }
        }
        if (cameraGranted) startCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                bind(future.get())
            } catch (e: Exception) {
                // Sin cámara, o la usa otra app: la pantalla sigue con la opción de la galería.
                Log.w(TAG, "No se pudo abrir la cámara", e)
                cameraGranted = false
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bind(provider: ProcessCameraProvider) {
        val previewUseCase = Preview.Builder().build().also { it.surfaceProvider = preview.surfaceProvider }
        // Un QR denso necesita más que los 640x480 de siempre; solo se mira el último fotograma.
        val selector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
            )
            .build()
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(selector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(analysisExecutor, ::analyze) }
        provider.unbindAll()
        val bound = provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, previewUseCase, analysis)
        camera = bound
        torchOn = false
        hasTorch = bound.cameraInfo.hasFlashUnit()
    }

    private fun toggleTorch() {
        val active = camera ?: return
        torchOn = !torchOn
        active.cameraControl.enableTorch(torchOn)
    }

    /** Enfoca y mide la luz donde se tocó la vista previa (coordenadas de la pantalla = de la vista). */
    private fun focusAt(x: Float, y: Float) {
        val active = camera ?: return
        val point = preview.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        active.cameraControl.startFocusAndMetering(action)
    }

    private fun analyze(image: ImageProxy) {
        try {
            if (found.get()) return
            val plane = image.planes[0]                            // plano Y: la luminancia
            val buffer = plane.buffer
            val luma = ByteArray(buffer.remaining()).also { buffer.get(it) }
            val text = QrReader.decodeLuminance(luma, plane.rowStride, image.width, image.height)
            if (text != null && found.compareAndSet(false, true)) runOnUiThread { review(text) }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo leer el fotograma", e)
        } finally {
            image.close()
        }
    }

    private fun review(text: String) {
        startActivity(Intent(this, CheckActivity::class.java).putExtra(CheckActivity.EXTRA_QR_TEXT, text))
        finish()
    }

    private fun review(image: Uri) {
        startActivity(
            Intent(this, CheckActivity::class.java)
                .putExtra(Intent.EXTRA_STREAM, image)
                .setData(image)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
        finish()
    }

    override fun onDestroy() {
        analysisExecutor.shutdown()
        super.onDestroy()
    }

    private companion object {
        const val TAG = "SaveOs"
    }
}
