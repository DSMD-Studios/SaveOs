package dev.escudo.app.ui

import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

private val scrim = Color(0xAA000000)

/** Escáner en vivo. Con la cámara permitida muestra la vista previa; si no, explica para qué se pide. */
@Composable
fun ScanScreen(
    preview: PreviewView,
    cameraGranted: Boolean,
    hasTorch: Boolean,
    torchOn: Boolean,
    onToggleTorch: () -> Unit,
    onTapFocus: (Float, Float) -> Unit,
    onRequestCamera: () -> Unit,
    onGallery: () -> Unit,
    onClose: () -> Unit,
) {
    if (!cameraGranted) {
        NeedsCamera(onRequestCamera, onGallery, onClose)
        return
    }
    // Último toque, para dibujar un aro un instante donde se enfocó.
    var focusAt by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(focusAt) {
        if (focusAt != null) {
            delay(900)
            focusAt = null
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ preview }, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectTapGestures { tap ->
                    focusAt = tap
                    onTapFocus(tap.x, tap.y)
                }
            },
        )
        Box(
            Modifier.align(Alignment.Center).size(260.dp)
                .border(3.dp, Color.White, RoundedCornerShape(24.dp)),
        )
        focusAt?.let { at ->
            val ring = 64.dp
            val half = with(LocalDensity.current) { (ring / 2).roundToPx() }
            Box(
                Modifier.offset { IntOffset(at.x.roundToInt() - half, at.y.roundToInt() - half) }
                    .size(ring).border(2.dp, Color(0xFFFFD54F), CircleShape),
            )
        }
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().background(scrim).safeDrawingPadding().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Apunta al código QR", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                "SaveOs lo revisa en tu teléfono. No abre nada ni guarda la imagen.",
                color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center,
            )
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(scrim).safeDrawingPadding().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (hasTorch) {
                TextButton(onClick = onToggleTorch) {
                    Text(if (torchOn) "Apagar la linterna" else "Encender la linterna", color = Color.White, fontSize = 16.sp)
                }
            }
            TextButton(onClick = onGallery) { Text("Elegir una imagen de la galería", color = Color.White, fontSize = 16.sp) }
            TextButton(onClick = onClose) { Text("Cerrar", color = Color.White, fontSize = 16.sp) }
        }
    }
}

@Composable
private fun NeedsCamera(onRequestCamera: () -> Unit, onGallery: () -> Unit, onClose: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Necesitamos la cámara", fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                "Solo se usa para leer el QR que apuntes. La imagen se revisa en tu teléfono y no se guarda ni se envía.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            PrimaryButton("Permitir la cámara", onRequestCamera)
            SecondaryButton("Elegir una imagen de la galería", onGallery)
            SecondaryButton("Cerrar", onClose)
            Text(
                "Si no aparece el permiso, actívalo en Ajustes > Apps > SaveOs > Permisos.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center,
            )
        }
    }
}
