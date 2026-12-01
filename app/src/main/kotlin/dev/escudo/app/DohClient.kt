package dev.escudo.app

import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * DNS sobre HTTPS (RFC 8484). Las URL usan la IP para no depender de otro DNS.
 * Las consultas permitidas salen del teléfono hacia estos proveedores: primero Cloudflare y,
 * solo si falla, Quad9. El que respondió bien queda como preferido, para no esperar el timeout
 * del caído en cada consulta.
 */
class DohClient(
    private val endpoints: List<URL> = listOf(URL("https://1.1.1.1/dns-query"), URL("https://9.9.9.9/dns-query")),
) {
    @Volatile
    private var preferred = 0

    @Throws(IOException::class)
    fun resolve(query: ByteArray): ByteArray {
        val start = preferred
        var failure: IOException? = null
        for (offset in endpoints.indices) {
            val index = (start + offset) % endpoints.size
            try {
                val answer = resolveWith(endpoints[index], query)
                preferred = index
                return answer
            } catch (e: IOException) {
                failure?.let(e::addSuppressed)
                failure = failure ?: e
            }
        }
        throw failure ?: IOException("Sin proveedores DoH")
    }

    private fun resolveWith(endpoint: URL, query: ByteArray): ByteArray {
        val connection = endpoint.openConnection() as HttpsURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", DNS_MESSAGE)
        connection.setRequestProperty("Accept", DNS_MESSAGE)
        connection.setFixedLengthStreamingMode(query.size)
        connection.outputStream.use { it.write(query) }

        val status = connection.responseCode
        if (status != 200) {
            connection.disconnect()
            throw IOException("DoH respondió $status")
        }
        // Cerrar el stream (sin disconnect) permite reutilizar la conexión TLS.
        return connection.inputStream.use { it.readBytes() }
    }

    private companion object {
        const val DNS_MESSAGE = "application/dns-message"
        const val TIMEOUT_MS = 2500
    }
}
