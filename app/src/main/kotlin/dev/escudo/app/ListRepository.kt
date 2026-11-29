package dev.escudo.app

import android.content.Context
import android.util.Log
import dev.escudo.core.Blocklist
import dev.escudo.core.ListSearch
import java.io.File
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Una lista pública. [minEntries] evita reemplazar una copia buena por una respuesta rota. */
data class ListSource(
    val id: String,
    val name: String,
    val page: String,              // proyecto original, para que cualquiera lo compruebe
    val url: String,
    val minEntries: Int,
)

/** Resumen de una lista tal como está guardada en el teléfono. [page] es null en la lista propia. */
data class ListSummary(
    val name: String,
    val page: String?,
    val entries: Int,
    val downloadedAt: Long,
    val samples: List<String>,
)

/**
 * Listas guardadas en el teléfono. Solo se descarga; nunca se envía qué se navega.
 * Los métodos hacen E/S: no llamarlos desde el hilo principal.
 */
object ListRepository {

    val sources = listOf(
        // Malware. Datos de URLhaus (abuse.ch), CC0, vía malware-filter.
        ListSource(
            "urlhaus",
            "Malware (URLhaus)",
            "https://urlhaus.abuse.ch/",
            "https://malware-filter.gitlab.io/malware-filter/urlhaus-filter-hosts.txt",
            100,
        ),
        // Phishing. Phishing.Database, licencia MIT.
        ListSource(
            "phishing",
            "Phishing (Phishing.Database)",
            "https://github.com/Phishing-Database/Phishing.Database",
            "https://raw.githubusercontent.com/Phishing-Database/Phishing.Database/master/phishing-domains-ACTIVE.txt",
            10_000,
        ),
    )

    private const val OWN_NAME = "Lista propia (incluye una entrada de prueba)"
    private const val SAMPLES = 6

    private const val TAG = "SaveOs"
    private const val PREFS = "listas"
    private const val MAX_BYTES = 40L * 1024 * 1024

    /** Base propia (assets) más las listas descargadas. */
    fun load(context: Context): Blocklist {
        val own = ownEntries(context)
        val downloaded = sources.asSequence()
            .map { fileFor(context, it) }
            .filter { it.exists() }
            .flatMap { file ->
                sequence {
                    file.bufferedReader().use { yieldAll(Blocklist.parseExternal(it.lineSequence())) }
                }
            }
        return Blocklist.build(own.asSequence() + downloaded)
    }

    /** Cuenta y muestra ejemplos de cada lista. Recorre los archivos: tarda unos segundos. */
    fun summaries(context: Context): List<ListSummary> {
        val own = ownEntries(context)
        val result = mutableListOf(ListSummary(OWN_NAME, null, own.size, 0, own.take(SAMPLES)))
        for (source in sources) {
            val file = fileFor(context, source)
            var total = 0
            var samples = emptyList<String>()
            if (file.exists()) {
                total = file.bufferedReader().use { Blocklist.parseExternal(it.lineSequence()).count() }
                samples = file.bufferedReader().use {
                    ListSearch.sample(Blocklist.parseExternal(it.lineSequence()), total, SAMPLES)
                }
            }
            result += ListSummary(source.name, source.page, total, file.lastModified(), samples)
        }
        return result
    }

    /** Nombres de las listas guardadas ahora mismo que cubren a [host]. */
    fun listsContaining(context: Context, host: String): List<String> {
        val found = mutableListOf<String>()
        if (ListSearch.findEntry(host, ownEntries(context).asSequence()) != null) found += OWN_NAME
        for (source in sources) {
            val file = fileFor(context, source)
            if (!file.exists()) continue
            val entry = file.bufferedReader().use {
                ListSearch.findEntry(host, Blocklist.parseExternal(it.lineSequence()))
            }
            if (entry != null) found += source.name
        }
        return found
    }

    private fun ownEntries(context: Context): List<String> =
        context.assets.open("blocklist.txt").bufferedReader().use { Blocklist.parseLines(it.lineSequence()).toList() }

    /** @return true si todas las fuentes quedaron al día. */
    @Synchronized
    fun update(context: Context): Boolean {
        var allOk = true
        for (source in sources) {
            try {
                download(context, source)
            } catch (e: IOException) {
                Log.w(TAG, "No se pudo actualizar ${source.id}: ${e.message}")
                allOk = false
            }
        }
        if (allOk) prefs(context).edit().putLong("updatedAt", System.currentTimeMillis()).apply()
        return allOk
    }

    /** Momento de la última actualización completa, o 0 si nunca hubo. */
    fun updatedAt(context: Context): Long = prefs(context).getLong("updatedAt", 0)

    private fun download(context: Context, source: ListSource) {
        val target = fileFor(context, source)
        val connection = URL(source.url).openConnection() as HttpsURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        val etag = prefs(context).getString("etag.${source.id}", null)
        if (etag != null && target.exists()) connection.setRequestProperty("If-None-Match", etag)
        try {
            when (val status = connection.responseCode) {
                HttpsURLConnection.HTTP_NOT_MODIFIED -> return
                HttpsURLConnection.HTTP_OK -> Unit
                else -> throw IOException("respuesta $status")
            }
            val temp = File(target.path + ".tmp")
            try {
                connection.inputStream.use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_BYTES) throw IOException("lista demasiado grande")
                            output.write(buffer, 0, read)
                        }
                    }
                }
                val entries = temp.bufferedReader().use { Blocklist.parseExternal(it.lineSequence()).count() }
                if (entries < source.minEntries) throw IOException("solo $entries entradas válidas")
                if (!temp.renameTo(target)) throw IOException("no se pudo guardar")
            } finally {
                temp.delete()
            }
            prefs(context).edit().putString("etag.${source.id}", connection.getHeaderField("ETag")).apply()
        } finally {
            connection.disconnect()
        }
    }

    private fun fileFor(context: Context, source: ListSource) = File(context.filesDir, "${source.id}.txt")

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
