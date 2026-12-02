package dev.escudo.core

/**
 * Caché en memoria de respuestas DNS (solo respuestas con registros y sin error), con el TTL de la propia
 * respuesta limitado a [MAX_TTL_SECONDS]. Ahorra consultas cifradas, batería y latencia.
 *
 * No decide nada de seguridad: el detector se aplica a cada consulta antes de mirar la caché, y los alias
 * se revisan también en las respuestas guardadas, así que una lista nueva o una excepción surten efecto al instante.
 * Vive solo mientras vive la sesión de la VPN; nunca se escribe en disco.
 */
class DnsCache(
    private val maxEntries: Int = 512,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class Key(val name: String, val type: Int, val dnsClass: Int, val dnssec: Boolean)
    private class Entry(val response: ByteArray, val storedAt: Long, val expiresAt: Long)
    private class Question(val key: Key, val end: Int)
    private class Record(val type: Int, val ttlAt: Int)

    private val entries = object : LinkedHashMap<Key, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, Entry>): Boolean = size > maxEntries
    }

    val size: Int get() = synchronized(entries) { entries.size }

    fun clear() = synchronized(entries) { entries.clear() }

    /** @return la respuesta guardada, adaptada a [query] (mismo ID y misma pregunta) y con el TTL restante, o null. */
    fun get(query: ByteArray): ByteArray? {
        val question = question(query) ?: return null
        val now = clock()
        val entry = synchronized(entries) {
            val found = entries[question.key] ?: return null
            if (now >= found.expiresAt) {
                entries.remove(question.key)
                return null
            }
            found
        }
        val reply = entry.response.copyOf()
        reply[0] = query[0]
        reply[1] = query[1]
        // La pregunta se devuelve tal cual llegó (algunos clientes alternan mayúsculas y comprueban el eco).
        System.arraycopy(query, HEADER_SIZE, reply, HEADER_SIZE, question.end - HEADER_SIZE)
        val elapsed = (now - entry.storedAt) / 1000
        for (record in records(reply) ?: return null) {
            if (record.type == TYPE_OPT) continue
            writeTtl(reply, record.ttlAt, maxOf(0L, readTtl(reply, record.ttlAt) - elapsed))
        }
        return reply
    }

    /** Guarda [response] si es cacheable: respuesta completa, sin error y con al menos un registro de TTL > 0. */
    fun put(query: ByteArray, response: ByteArray) {
        val question = question(query) ?: return
        if (response.size < HEADER_SIZE || response.size > MAX_RESPONSE) return
        if (response[2].toInt() and 0x80 == 0) return                  // no es una respuesta
        if (response[2].toInt() and 0x02 != 0) return                  // truncada
        if (response[3].toInt() and 0x0F != 0) return                  // con error (NXDOMAIN, SERVFAIL...)
        if (DnsParser.u16(response, 6) == 0) return                    // sin respuestas
        val ttls = (records(response) ?: return)
            .filter { it.type != TYPE_OPT }
            .map { readTtl(response, it.ttlAt) }
        val ttl = minOf(ttls.minOrNull() ?: return, MAX_TTL_SECONDS)
        if (ttl <= 0) return
        val now = clock()
        synchronized(entries) { entries[question.key] = Entry(response.copyOf(), now, now + ttl * 1000) }
    }

    private fun question(query: ByteArray): Question? {
        val name = DnsParser.parseQueryName(query) ?: return null
        if (DnsParser.u16(query, 4) != 1) return null                  // una sola pregunta
        val nameEnd = DnsParser.skipName(query, HEADER_SIZE) ?: return null
        val end = nameEnd + 4
        if (end > query.size) return null
        val key = Key(name, DnsParser.u16(query, nameEnd), DnsParser.u16(query, nameEnd + 2), dnssecOk(query, end))
        return Question(key, end)
    }

    /** El bit DO del registro OPT: con DNSSEC la respuesta lleva firmas, así que no se mezcla con la normal. */
    private fun dnssecOk(query: ByteArray, afterQuestion: Int): Boolean {
        if (DnsParser.u16(query, 10) < 1) return false
        val p = afterQuestion
        if (p + 11 > query.size || query[p].toInt() != 0 || DnsParser.u16(query, p + 1) != TYPE_OPT) return false
        return DnsParser.u16(query, p + 7) and 0x8000 != 0
    }

    /** Posición del TTL de cada registro de la respuesta, o null si el paquete está mal formado. */
    private fun records(packet: ByteArray): List<Record>? {
        if (packet.size < HEADER_SIZE) return null
        var pos = HEADER_SIZE
        repeat(DnsParser.u16(packet, 4)) {
            pos = DnsParser.skipName(packet, pos) ?: return null
            pos += 4
        }
        val total = DnsParser.u16(packet, 6) + DnsParser.u16(packet, 8) + DnsParser.u16(packet, 10)
        val result = ArrayList<Record>()
        repeat(total) {
            pos = DnsParser.skipName(packet, pos) ?: return null
            if (pos + 10 > packet.size) return null
            val length = DnsParser.u16(packet, pos + 8)
            if (pos + 10 + length > packet.size) return null
            result += Record(DnsParser.u16(packet, pos), pos + 4)
            pos += 10 + length
        }
        return result
    }

    /** RFC 2181: un TTL con el bit alto activo cuenta como 0. */
    private fun readTtl(packet: ByteArray, at: Int): Long {
        val value = (DnsParser.u16(packet, at).toLong() shl 16) or DnsParser.u16(packet, at + 2).toLong()
        return if (value >= 0x80000000L) 0 else value
    }

    private fun writeTtl(packet: ByteArray, at: Int, value: Long) {
        packet[at] = (value shr 24).toByte()
        packet[at + 1] = (value shr 16).toByte()
        packet[at + 2] = (value shr 8).toByte()
        packet[at + 3] = value.toByte()
    }

    companion object {
        const val MAX_TTL_SECONDS = 300L
        private const val MAX_RESPONSE = 4096
        private const val HEADER_SIZE = 12
        private const val TYPE_OPT = 41
    }
}
