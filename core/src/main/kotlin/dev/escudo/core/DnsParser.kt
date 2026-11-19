package dev.escudo.core

/** Extrae el nombre consultado (QNAME) de un paquete DNS (UDP payload). */
object DnsParser {
    private const val HEADER_SIZE = 12
    private const val MAX_NAME_LENGTH = 253

    /** @return el dominio en minúsculas, o null si el paquete no es una consulta válida. */
    fun parseQueryName(packet: ByteArray): String? {
        if (packet.size <= HEADER_SIZE) return null
        val isResponse = (packet[2].toInt() and 0x80) != 0
        val questionCount = ((packet[4].toInt() and 0xFF) shl 8) or (packet[5].toInt() and 0xFF)
        if (isResponse || questionCount < 1) return null

        val labels = mutableListOf<String>()
        var pos = HEADER_SIZE
        var total = 0
        while (true) {
            if (pos >= packet.size) return null
            val len = packet[pos].toInt() and 0xFF
            if (len == 0) break
            if (len and 0xC0 != 0) return null            // punteros de compresión: no válidos en la pregunta
            if (pos + 1 + len > packet.size) return null
            total += len + 1
            if (total > MAX_NAME_LENGTH) return null
            labels += String(packet, pos + 1, len, Charsets.US_ASCII).lowercase()
            pos += 1 + len
        }
        return labels.takeIf { it.isNotEmpty() }?.joinToString(".")
    }
}
