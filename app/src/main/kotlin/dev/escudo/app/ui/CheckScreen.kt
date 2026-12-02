package dev.escudo.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.escudo.app.R

enum class CheckKind { DANGER, CAUTION, PAYMENT, UNKNOWN, NEUTRAL }

data class CheckResult(
    val kind: CheckKind,
    val title: String,
    val subtitle: String,
    val label: String? = null,
    val highlight: String? = null,
    val body: String = "",
    val openUrl: String? = null,
    val raw: String? = null,
    /** Se puede guardar este QR de pago como confiable. */
    val canSave: Boolean = false,
    /** Este QR ya está guardado y se puede quitar. */
    val canForget: Boolean = false,
)

@Composable
fun Analyzing() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator(Modifier.size(72.dp))
            Text("Revisando…", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("No se abre nada mientras revisamos.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun CheckResultScreen(
    result: CheckResult,
    onOpen: (String) -> Unit,
    onMismatch: () -> Unit,
    onClose: () -> Unit,
    onSave: () -> Unit = {},
    onForget: () -> Unit = {},
) {
    var showRaw by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val (header, onHeader) = when (result.kind) {
        CheckKind.DANGER -> Tones.danger to Color.White
        CheckKind.CAUTION -> Tones.caution to Tones.onCaution
        CheckKind.PAYMENT, CheckKind.NEUTRAL -> scheme.secondaryContainer to scheme.onSecondaryContainer
        CheckKind.UNKNOWN -> scheme.surfaceVariant to scheme.onSurface
    }
    val icon = when (result.kind) {
        CheckKind.DANGER -> R.drawable.ic_peligro
        CheckKind.CAUTION -> R.drawable.ic_cuidado
        CheckKind.UNKNOWN -> R.drawable.ic_duda
        else -> null
    }
    Surface(Modifier.fillMaxSize(), color = scheme.surface) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Column(
                Modifier.fillMaxWidth().background(header).statusBarsPadding().padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                icon?.let { Icon(painterResource(it), contentDescription = null, tint = onHeader, modifier = Modifier.size(64.dp)) }
                Text(result.title, color = onHeader, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
                Text(result.subtitle, color = onHeader, fontSize = 16.sp)
            }
            Column(Modifier.navigationBarsPadding().padding(28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                result.label?.let { Text(it, color = scheme.onSurfaceVariant, fontSize = 14.sp) }
                result.highlight?.let { Text(it, fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold) }
                if (result.body.isNotEmpty()) Text(result.body, color = scheme.onSurfaceVariant, fontSize = 16.sp)

                val url = result.openUrl
                when {
                    // Sospechoso: lo destacado es no abrir.
                    result.kind == CheckKind.CAUTION && url != null -> {
                        PrimaryButton("No abrir", onClose)
                        SecondaryButton("Abrir de todos modos") { onOpen(url) }
                    }
                    result.kind == CheckKind.NEUTRAL && url != null -> {
                        PrimaryButton("Abrir enlace") { onOpen(url) }
                        SecondaryButton("Cerrar", onClose)
                    }
                    result.kind == CheckKind.PAYMENT -> {
                        PrimaryButton("Entendido", onClose)
                        if (result.canSave) SecondaryButton("Guardar este QR como confiable", onSave)
                        if (result.canForget) SecondaryButton("Quitar de mis QR guardados", onForget)
                        SecondaryButton("El nombre no coincide", onMismatch)
                    }
                    else -> PrimaryButton("Cerrar", onClose)
                }
                result.raw?.let { raw ->
                    if (showRaw) {
                        SelectionContainer { Text(raw, fontSize = 13.sp) }
                    } else {
                        SecondaryButton("Ver el contenido completo") { showRaw = true }
                    }
                }
            }
        }
    }
}
