package dev.escudo.app.ui

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colores de estado. El verde solo significa "protección encendida", nunca "sitio seguro". */
object Tones {
    val danger = Color(0xFFB3261E)
    val caution = Color(0xFFFFD66B)
    val onCaution = Color(0xFF2E1E00)
    val noticeBackground = Color(0xFFFFF1CC)
    val onNotice = Color(0xFF5C3C00)

    val protectedColor: Color
        @Composable get() = if (LocalDarkTheme.current) Color(0xFF6FD3A0) else Color(0xFF1D7A4C)
    val protectedBackground: Color
        @Composable get() = if (LocalDarkTheme.current) Color(0xFF143527) else Color(0xFFDFF2E8)
}

private val light = lightColorScheme(
    primary = Color(0xFF14508C), onPrimary = Color.White,
    secondaryContainer = Color(0xFFE3EDF7), onSecondaryContainer = Color(0xFF12202E),
    background = Color(0xFFF4F6F8), onBackground = Color(0xFF12202E),
    surface = Color.White, onSurface = Color(0xFF12202E),
    surfaceVariant = Color(0xFFE6EAEE), onSurfaceVariant = Color(0xFF46586A),
    surfaceContainer = Color.White, error = Tones.danger,
)

private val dark = darkColorScheme(
    primary = Color(0xFF9CC7F2), onPrimary = Color(0xFF0B2A47),
    secondaryContainer = Color(0xFF1F3A55), onSecondaryContainer = Color(0xFFEAF0F6),
    background = Color(0xFF0F1720), onBackground = Color(0xFFEAF0F6),
    surface = Color(0xFF1A2530), onSurface = Color(0xFFEAF0F6),
    surfaceVariant = Color(0xFF27333F), onSurfaceVariant = Color(0xFFA9B8C7),
    surfaceContainer = Color(0xFF1A2530), error = Color(0xFFFFB4AB),
)

val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun EscudoTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    ThemeSetting.load(context)
    val isDark = ThemeSetting.isDark(isSystemInDarkTheme())

    // Los iconos de las barras del sistema deben contrastar con el tema elegido, no con el del teléfono.
    val activity = context as? ComponentActivity
    LaunchedEffect(isDark) {
        val transparent = android.graphics.Color.TRANSPARENT
        val style = SystemBarStyle.auto(transparent, transparent) { isDark }
        activity?.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
    CompositionLocalProvider(LocalDarkTheme provides isDark) {
        MaterialTheme(colorScheme = if (isDark) dark else light, content = content)
    }
}

@Composable
fun PrimaryButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(label, fontSize = 17.sp)
    }
}

/** Botón principal apagado, para mientras algo está cargando. */
@Composable
fun BusyButton(label: String) {
    Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Text(label, fontSize = 17.sp)
    }
}

@Composable
fun SecondaryButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(label, fontSize = 16.sp)
    }
}
