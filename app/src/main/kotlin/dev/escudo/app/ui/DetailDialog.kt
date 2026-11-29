package dev.escudo.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Por qué apareció un aviso, y qué hacer con él. [lists] es null mientras se está buscando. */
@Composable
fun DetailDialog(
    item: ActivityItem,
    lists: List<String>?,
    onAllowTemporary: () -> Unit,
    onAllowAlways: () -> Unit,
    onClose: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Text(
                if (item.blocked) "Sitio bloqueado" else "Sitio sospechoso",
                color = if (item.blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(item.host, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Section("Motivo", item.reason)
                Section(
                    "En las listas guardadas hoy",
                    when {
                        lists == null -> "Buscando…"
                        lists.isEmpty() -> "En ninguna. El aviso viene de las reglas, o la lista cambió después."
                        else -> lists.joinToString("\n")
                    },
                )
                Section("Cuándo", "Primera vez: ${item.firstSeen}\nÚltima vez: ${item.lastSeen}\nVeces: ${item.times}")
                Text(
                    if (item.blocked) "Permítelo solo si sabes que es legítimo." else "No ingreses claves ni códigos en él.",
                    color = muted, fontSize = 14.sp,
                )
                // Los botones van aquí dentro porque son tres y no caben en la fila del diálogo.
                if (item.blocked) {
                    SecondaryButton("Permitir 10 minutos", onAllowTemporary)
                    SecondaryButton("Permitir siempre", onAllowAlways)
                } else {
                    SecondaryButton("Es de confianza", onAllowAlways)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text(if (item.blocked) "Mantener bloqueado" else "Cerrar") }
        },
    )
}

@Composable
private fun Section(title: String, body: String) {
    Column {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(body, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
