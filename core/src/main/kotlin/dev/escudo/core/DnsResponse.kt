package dev.escudo.core

/** Construye respuestas DNS sin registros (para bloquear o señalar un fallo). */
object DnsResponse {
    const val SERVER_FAILURE = 2
    const val NAME_ERROR = 3   // NXDOMAIN

    private const val HEADER_SIZE = 12

    /** @return la respuesta con la misma pregunta y el RCODE indicado, o null si la consulta es inválida. */
    fun error(query: ByteArray, rcode: Int): ByteArray? {
        if (DnsParser.parseQueryName(query) == null) return null
        var pos = HEADER_SIZE
        while (query[pos].toInt() != 0) pos += (query[pos].toInt() and 0xFF) + 1
        val questionEnd = pos + 1 + 4                      // byte nulo + QTYPE + QCLASS
        if (questionEnd > query.size) return null

        val response = query.copyOf(questionEnd)
        response[2] = (0x80 or (query[2].toInt() and 0x79)).toByte()   // QR=1, conserva opcode y RD
        response[3] = (0x80 or (rcode and 0x0F)).toByte()             // RA=1
        response[4] = 0
        response[5] = 1                                               // una pregunta
        response.fill(0, 6, HEADER_SIZE)                              // sin registros
        return response
    }
}
