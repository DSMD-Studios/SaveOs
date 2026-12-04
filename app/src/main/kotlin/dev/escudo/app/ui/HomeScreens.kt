package dev.escudo.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.escudo.app.R

enum class Protection { ON, OFF, BROKEN, STARTING }

data class HomeState(
    val protection: Protection,
    val blockedToday: Int,
    val listsLabel: String,
    val notificationsOff: Boolean,
)

data class ActivityItem(
    val host: String,
    val label: String,
    val blocked: Boolean,
    val reason: String,
    val firstSeen: String,
    val lastSeen: String,
    val times: Int,
)
data class ExceptionItem(val host: String, val label: String)

data class SettingsState(
    val listsDetail: String,
    val updating: Boolean,
    val popupsAllowed: Boolean,
)

@Composable
private fun Screen(
    title: String,
    action: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            action()
        }
        content()
    }
}

@Composable
private fun Card(
    background: Color = MaterialTheme.colorScheme.surface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
    Surface(
        color = background,
        shape = RoundedCornerShape(16.dp),
        modifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
private fun Muted(text: String, center: Boolean = false) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 15.sp,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
        modifier = if (center) Modifier.fillMaxWidth() else Modifier,
    )
}

@Composable
private fun Link(label: String, color: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(label, color = color, fontSize = 15.sp) }
}

@Composable
private fun StatusBadge(@DrawableRes icon: Int, background: Color, tint: Color) {
    Box(Modifier.size(168.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(92.dp))
    }
}

@Composable
fun HomeScreen(
    state: HomeState,
    onToggle: () -> Unit,
    onScanQr: () -> Unit,
    onCheckQr: () -> Unit,
    onNetworkSettings: () -> Unit,
) {
    val context = LocalContext.current
    val isDark = LocalDarkTheme.current
    val themeButton: @Composable () -> Unit = {
        IconButton(onClick = { ThemeSetting.choose(context, !isDark) }) {
            Icon(
                painterResource(if (isDark) R.drawable.ic_sol else R.drawable.ic_luna),
                contentDescription = if (isDark) "Cambiar a tema claro" else "Cambiar a tema oscuro",
                modifier = Modifier.size(24.dp),
            )
        }
    }
    Screen("SaveOs", themeButton) {
        Column(
            Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (state.protection) {
                Protection.ON -> StatusBadge(R.drawable.ic_protegido, Tones.protectedBackground, Tones.protectedColor)
                Protection.BROKEN -> StatusBadge(R.drawable.ic_problema, Tones.noticeBackground, Tones.onNotice)
                Protection.STARTING -> Box(
                    Modifier.size(168.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(Modifier.size(88.dp), strokeWidth = 6.dp)
                }
                Protection.OFF -> StatusBadge(
                    R.drawable.ic_vacio,
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                when (state.protection) {
                    Protection.ON -> "Estás protegido"
                    Protection.BROKEN -> "No estás protegido"
                    Protection.OFF -> "Protección apagada"
                    Protection.STARTING -> "Activando…"
                },
                fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
            Muted(
                when (state.protection) {
                    Protection.ON -> "SaveOs revisa los sitios a los que se conecta tu teléfono."
                    Protection.BROKEN -> "Un ajuste del teléfono está impidiendo que SaveOs revise los sitios."
                    Protection.OFF -> "Actívala para que SaveOs revise los sitios a los que entras."
                    Protection.STARTING -> "Cargando las listas de sitios peligrosos. Tarda unos segundos."
                },
                center = true,
            )
        }
        if (state.protection == Protection.BROKEN) {
            Card(Tones.noticeBackground) {
                Text("Cambia \"DNS privado\"", color = Tones.onNotice, fontWeight = FontWeight.Bold)
                Text("En los ajustes de red, ponlo en Automático o Desactivado.", color = Tones.onNotice, fontSize = 15.sp)
            }
        }
        if (state.notificationsOff) {
            Card(Tones.noticeBackground) {
                Text("Las notificaciones están desactivadas: no verás los avisos.", color = Tones.onNotice, fontSize = 15.sp)
            }
        }
        Card {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("${state.blockedToday}", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Muted("bloqueados hoy")
                }
                Column(Modifier.weight(1f)) {
                    Text(state.listsLabel, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Muted("listas actualizadas")
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        when (state.protection) {
            Protection.ON -> {
                PrimaryButton("Escanear un QR", onScanQr)
                SecondaryButton("Revisar una imagen", onCheckQr)
                SecondaryButton("Pausar protección", onToggle)
            }
            Protection.OFF -> {
                PrimaryButton("Activar protección", onToggle)
                SecondaryButton("Escanear un QR", onScanQr)
                SecondaryButton("Revisar una imagen", onCheckQr)
            }
            Protection.STARTING -> {
                BusyButton("Activando…")
                SecondaryButton("Escanear un QR", onScanQr)
                SecondaryButton("Revisar una imagen", onCheckQr)
            }
            Protection.BROKEN -> {
                PrimaryButton("Abrir ajustes de red", onNetworkSettings)
                SecondaryButton("Escanear un QR", onScanQr)
                SecondaryButton("Revisar una imagen", onCheckQr)
                SecondaryButton("Pausar protección", onToggle)
            }
        }
    }
}

@Composable
fun ActivityScreen(
    items: List<ActivityItem>,
    exceptions: List<ExceptionItem>,
    onOpen: (ActivityItem) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
) {
    Screen("Actividad") {
        if (items.isEmpty() && exceptions.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(top = 96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_vacio), contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(80.dp),
                )
                Text("Nada que mostrar", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Muted("Cuando SaveOs bloquee o marque un sitio, aparecerá aquí.", center = true)
            }
        }
        if (items.isNotEmpty()) Muted("Toca un aviso para ver por qué apareció.")
        for (item in items) {
            Card(onClick = { onOpen(item) }) {
                Text(
                    item.label,
                    color = if (item.blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp, fontWeight = FontWeight.Bold,
                )
                Text(item.host, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Link("Ver detalle") { onOpen(item) }
            }
        }
        if (exceptions.isNotEmpty()) {
            Muted("Sitios que permitiste")
            for (item in exceptions) {
                Card {
                    Text(item.host, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Muted(item.label)
                    Link("Quitar", MaterialTheme.colorScheme.error) { onRemove(item.host) }
                }
            }
        }
        if (items.isNotEmpty()) SecondaryButton("Borrar historial", onClear)
    }
}

@Composable
fun SettingsScreen(
    state: SettingsState,
    onUpdateLists: () -> Unit,
    onPopups: () -> Unit,
    onTestPopup: () -> Unit,
    onViewLists: () -> Unit,
    onVpnSettings: () -> Unit,
    onDeleteData: () -> Unit,
) {
    Screen("Ajustes") {
        Card {
            Text("Listas de amenazas", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Muted(state.listsDetail)
            Link(if (state.updating) "Actualizando…" else "Actualizar ahora") { if (!state.updating) onUpdateLists() }
            Link("Ver fuentes y buscar un dominio", onClick = onViewLists)
        }
        Card {
            Text("Alertas en pantalla", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Muted(
                if (state.popupsAllowed) "Activadas: verás una ventana cuando se bloquee o marque un sitio."
                else "Desactivadas: recibirás el aviso como notificación."
            )
            Link(if (state.popupsAllowed) "Cambiar permiso" else "Activar", onClick = onPopups)
            Link("Probar la alerta", onClick = onTestPopup)
            Muted(
                "En algunos teléfonos (por ejemplo Xiaomi) hay que permitir además \"Mostrar ventanas " +
                    "emergentes en segundo plano\" en los permisos de la app."
            )
        }
        Card {
            Text("Protección siempre activa", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Muted("Hace que Android encienda SaveOs al arrancar el teléfono.")
            Link("Abrir ajustes de VPN", onClick = onVpnSettings)
        }
        Card {
            Text("Tu privacidad", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Muted(
                "El historial se queda en tu teléfono. Para abrir los sitios permitidos, la consulta de su nombre " +
                    "se envía cifrada a Cloudflare."
            )
            Link("Borrar mis datos", MaterialTheme.colorScheme.error, onDeleteData)
        }
        Muted("Datos de URLhaus y Phishing.Database. Lector de QR: ZXing.")
    }
}

/** Pantalla completa con explicación y dos opciones: primera vez y permiso de pop-up. */
@Composable
fun ExplainScreen(
    title: String,
    paragraphs: List<Pair<String, String>>,
    primary: String,
    onPrimary: () -> Unit,
    secondary: String,
    onSecondary: () -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.safeDrawingPadding().padding(28.dp)) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_protegido), contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(64.dp),
                )
                Text(title, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
                for ((heading, body) in paragraphs) {
                    Column {
                        if (heading.isNotEmpty()) Text(heading, fontWeight = FontWeight.Bold)
                        Muted(body)
                    }
                }
            }
            PrimaryButton(primary, onPrimary)
            SecondaryButton(secondary, onSecondary)
        }
    }
}
