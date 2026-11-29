package dev.escudo.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.escudo.app.ListSummary
import dev.escudo.core.ListSearch
import dev.escudo.core.Verdict
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

sealed interface SearchState {
    data object Idle : SearchState
    data object Invalid : SearchState
    data object Searching : SearchState
    data class Done(val host: String, val verdict: Verdict, val reason: String, val lists: List<String>) : SearchState
}

/** De dónde sale el número de dominios y cómo comprobarlo. [summaries] es null mientras se cuenta. */
@Composable
fun ListsScreen(
    summaries: List<ListSummary>?,
    search: SearchState,
    total: Int,
    onSearch: (String) -> Unit,
    onOpenSource: (String) -> Unit,
    onBack: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val numbers = NumberFormat.getIntegerInstance()

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(onClick = onBack) { Text("Volver") }
            Text("Listas de amenazas", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(
                (if (total > 0) "${numbers.format(total)} dominios distintos en uso. " else "") +
                    "Los repetidos entre listas se cuentan una vez. Estar en una lista significa que la fuente lo " +
                    "reportó; SaveOs no comprueba si sigue activo.",
                color = muted, fontSize = 15.sp,
            )

            Block {
                Text("Buscar un dominio", fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Ejemplo: example.net") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                PrimaryButton("Buscar") { onSearch(query) }
                when (search) {
                    SearchState.Idle -> Unit
                    SearchState.Invalid -> Text("Escribe un dominio, como sitio.com.", color = muted)
                    SearchState.Searching -> Text("Buscando…", color = muted)
                    is SearchState.Done -> {
                        Text(ListSearch.defang(search.host), fontWeight = FontWeight.Bold)
                        Text(
                            when (search.verdict) {
                                Verdict.BLOCK -> "SaveOs lo bloquearía. ${search.reason}."
                                Verdict.SUSPICIOUS -> "SaveOs avisaría como sospechoso. ${search.reason}."
                                Verdict.ALLOW -> "SaveOs lo dejaría pasar. ${search.reason}."
                            }
                        )
                        Text(
                            if (search.lists.isEmpty()) "No está en ninguna lista."
                            else "Está en: ${search.lists.joinToString(", ")}",
                            color = muted,
                        )
                    }
                }
            }

            if (summaries == null) Text("Contando dominios de cada fuente…", color = muted)
            for (summary in summaries.orEmpty()) {
                Block {
                    Text(summary.name, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("${numbers.format(summary.entries)} dominios", fontSize = 16.sp)
                    if (summary.downloadedAt > 0) {
                        val date = DateFormat.getDateInstance().format(Date(summary.downloadedAt))
                        Text("Copia descargada el $date", color = muted, fontSize = 14.sp)
                    }
                    if (summary.samples.isNotEmpty()) {
                        Text("Ejemplos (no los visites):", color = muted, fontSize = 14.sp)
                        for (sample in summary.samples) {
                            Text(ListSearch.defang(sample), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                        }
                    }
                    summary.page?.let { page ->
                        TextButton(onClick = { onOpenSource(page) }) { Text("Abrir la fuente original") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Block(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}
