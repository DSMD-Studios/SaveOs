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

    /**
     * Destinos de los registros CNAME de una respuesta, en minúsculas. Un dominio limpio puede ser
     * solo un alias de uno bloqueado. Tolera paquetes truncados o con punteros mal formados.
     */
    fun parseCnames(packet: ByteArray): List<String> {
        if (packet.size <= HEADER_SIZE || (packet[2].toInt() and 0x80) == 0) return emptyList()
        val questions = u16(packet, 4)
        val answers = u16(packet, 6)
        var pos = HEADER_SIZE
        repeat(questions) {
            pos = skipName(packet, pos) ?: return emptyList()
            pos += 4                                            // QTYPE + QCLASS
        }
        val result = mutableListOf<String>()
        repeat(answers) {
            pos = skipName(packet, pos) ?: return result
            if (pos + 10 > packet.size) return result
            val type = u16(packet, pos)
            val length = u16(packet, pos + 8)
            val data = pos + 10
            if (data + length > packet.size) return result
            if (type == TYPE_CNAME) readName(packet, data)?.let { result += it }
            pos = data + length
        }
        return result
    }

    /** Posición siguiente al nombre que empieza en [start] (un puntero ocupa 2 bytes), o null si es inválido. */
    internal fun skipName(packet: ByteArray, start: Int): Int? {
        var pos = start
        while (pos < packet.size) {
            val len = packet[pos].toInt() and 0xFF
            when {
                len == 0 -> return pos + 1
                len and 0xC0 == 0xC0 -> return if (pos + 1 < packet.size) pos + 2 else null
                len and 0xC0 != 0 -> return null
                else -> pos += 1 + len
            }
        }
        return null
    }

    /** Lee un nombre siguiendo punteros de compresión, con un tope de saltos contra bucles. */
    private fun readName(packet: ByteArray, start: Int): String? {
        val labels = mutableListOf<String>()
        var pos = start
        var jumps = 0
        var total = 0
        while (pos < packet.size) {
            val len = packet[pos].toInt() and 0xFF
            when {
                len == 0 -> return labels.takeIf { it.isNotEmpty() }?.joinToString(".")
                len and 0xC0 == 0xC0 -> {
                    if (pos + 1 >= packet.size || ++jumps > MAX_JUMPS) return null
                    pos = ((len and 0x3F) shl 8) or (packet[pos + 1].toInt() and 0xFF)
                }
                len and 0xC0 != 0 -> return null
                else -> {
                    if (pos + 1 + len > packet.size) return null
                    total += len + 1
                    if (total > MAX_NAME_LENGTH) return null
                    labels += String(packet, pos + 1, len, Charsets.US_ASCII).lowercase()
                    pos += 1 + len
                }
            }
        }
        return null
    }

    internal fun u16(packet: ByteArray, at: Int) = ((packet[at].toInt() and 0xFF) shl 8) or (packet[at + 1].toInt() and 0xFF)

    private const val TYPE_CNAME = 5
    private const val MAX_JUMPS = 16
}
