package dev.escudo.app

import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * DNS sobre HTTPS (RFC 8484). La URL usa la IP para no depender de otro DNS.
 * Las consultas permitidas salen del teléfono hacia este proveedor (Cloudflare).
 */
class DohClient(private val endpoint: URL = URL("https://1.1.1.1/dns-query")) {

    @Throws(IOException::class)
    fun resolve(query: ByteArray): ByteArray {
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
        const val TIMEOUT_MS = 4000
    }
}
