package dev.escudo.app

import android.content.Context
import android.util.Log
import dev.escudo.core.Blocklist
import java.io.File
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Una lista pública. [minEntries] evita reemplazar una copia buena por una respuesta rota. */
data class ListSource(val id: String, val url: String, val minEntries: Int)

/**
 * Listas guardadas en el teléfono. Solo se descarga; nunca se envía qué se navega.
 * Los métodos hacen E/S: no llamarlos desde el hilo principal.
 */
object ListRepository {

    val sources = listOf(
        // Malware. Datos de URLhaus (abuse.ch), CC0, vía malware-filter.
        ListSource("urlhaus", "https://malware-filter.gitlab.io/malware-filter/urlhaus-filter-hosts.txt", 100),
        // Phishing. Phishing.Database, licencia MIT.
        ListSource(
            "phishing",
            "https://raw.githubusercontent.com/Phishing-Database/Phishing.Database/master/phishing-domains-ACTIVE.txt",
            10_000,
        ),
    )

    private const val TAG = "Escudo"
    private const val PREFS = "listas"
    private const val MAX_BYTES = 40L * 1024 * 1024

    /** Base propia (assets) más las listas descargadas. */
    fun load(context: Context): Blocklist {
        val own = context.assets.open("blocklist.txt").bufferedReader().use { reader ->
            Blocklist.parseLines(reader.lineSequence()).toList()
        }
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
