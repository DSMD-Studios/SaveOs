package dev.escudo.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DnsCacheTest {
    private var now = 1_000_000L
    private val cache = DnsCache(maxEntries = 3, clock = { now })

    private fun name(host: String): ByteArray =
        host.split('.').flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() }.toByteArray() + 0

    private fun u16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
    private fun u32(v: Long) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())

    /** Consulta con ID, tipo y, si se pide, un OPT de EDNS (con o sin el bit DO). */
    private fun query(host: String, id: Int = 0x1234, type: Int = 1, edns: Boolean = true, dnssec: Boolean = false): ByteArray {
        val header = u16(id) + byteArrayOf(0x01, 0x00) + u16(1) + u16(0) + u16(0) + u16(if (edns) 1 else 0)
        val opt = if (edns) byteArrayOf(0) + u16(41) + u16(4096) + byteArrayOf(0, 0) + u16(if (dnssec) 0x8000 else 0) + u16(0) else ByteArray(0)
        return header + name(host) + u16(type) + u16(1) + opt
    }

    private fun answer(ttl: Long, data: ByteArray = byteArrayOf(1, 2, 3, 4)) =
        byteArrayOf(0xC0.toByte(), 12) + u16(1) + u16(1) + u32(ttl) + u16(data.size) + data

    /** Respuesta a [query] con los registros dados; el OPT del final lleva en su "TTL" las banderas de EDNS. */
    private fun response(query: ByteArray, vararg answers: ByteArray, flags: Int = 0x8180, withOpt: Boolean = true): ByteArray {
        val end = DnsParser.skipName(query, 12)!! + 4
        val header = query.copyOfRange(0, 2) + u16(flags) + u16(1) + u16(answers.size) + u16(0) + u16(if (withOpt) 1 else 0)
        val opt = if (withOpt) byteArrayOf(0) + u16(41) + u16(4096) + u32(0x00008000) + u16(0) else ByteArray(0)
        return header + query.copyOfRange(12, end) + answers.fold(ByteArray(0)) { acc, a -> acc + a } + opt
    }

    private fun ttlOf(response: ByteArray, index: Int = 0): Long {
        // Primer registro: tras cabecera (12) y pregunta; se busca el primer puntero 0xC0 0x0C.
        val first = (12 until response.size - 1).first { response[it] == 0xC0.toByte() && response[it + 1] == 12.toByte() }
        val at = first + 2 + 4 + index * 16
        return ((response[at].toLong() and 0xFF) shl 24) or ((response[at + 1].toLong() and 0xFF) shl 16) or
            ((response[at + 2].toLong() and 0xFF) shl 8) or (response[at + 3].toLong() and 0xFF)
    }

    @Test
    fun `devuelve la respuesta guardada con el ID de la nueva consulta`() {
        val first = query("ejemplo.com", id = 0x1111)
        cache.put(first, response(first, answer(60)))
        val hit = assertNotNull(cache.get(query("ejemplo.com", id = 0x2222)))
        assertEquals(0x22, hit[0].toInt())
        assertEquals(0x22, hit[1].toInt())
        assertEquals(1, cache.size)
    }

    @Test
    fun `el TTL baja con el tiempo y la entrada caduca`() {
        val q = query("ejemplo.com")
        cache.put(q, response(q, answer(60)))
        now += 20_000
        assertEquals(40, ttlOf(assertNotNull(cache.get(q))))
        now += 39_999
        assertNotNull(cache.get(q))
        now += 1
        assertNull(cache.get(q))
        assertEquals(0, cache.size)
    }

    @Test
    fun `usa el TTL menor y lo limita a cinco minutos`() {
        val q = query("ejemplo.com")
        cache.put(q, response(q, answer(100_000), answer(30, byteArrayOf(5, 6, 7, 8))))
        now += 31_000
        assertNull(cache.get(q))                                           // caducó con el TTL de 30 s

        cache.put(q, response(q, answer(86_400)))
        now += 299_000
        assertNotNull(cache.get(q))
        now += 1_000
        assertNull(cache.get(q))                                           // tope de 300 s
    }

    @Test
    fun `no guarda errores, truncadas, vacias, TTL cero ni consultas`() {
        val q = query("ejemplo.com")
        cache.put(q, response(q, answer(60), flags = 0x8183))              // NXDOMAIN
        cache.put(q, response(q, answer(60), flags = 0x8182))              // SERVFAIL
        cache.put(q, response(q, answer(60), flags = 0x8380))              // truncada
        cache.put(q, response(q))                                          // sin respuestas
        cache.put(q, response(q, answer(0)))                               // TTL 0
        cache.put(q, response(q, answer(0x80000000L)))                     // TTL con el bit alto = 0
        cache.put(q, q)                                                    // no es una respuesta
        cache.put(q, ByteArray(5))
        assertEquals(0, cache.size)
    }

    @Test
    fun `no mezcla tipos ni consultas con DNSSEC`() {
        val a = query("ejemplo.com", type = 1)
        cache.put(a, response(a, answer(60)))
        assertNull(cache.get(query("ejemplo.com", type = 28)))
        assertNull(cache.get(query("ejemplo.com", dnssec = true)))
        assertNotNull(cache.get(query("ejemplo.com", edns = false)))        // sin DO: es la misma respuesta
    }

    @Test
    fun `devuelve la pregunta con las mayusculas de la consulta nueva`() {
        val lower = query("ejemplo.com")
        cache.put(lower, response(lower, answer(60)))
        val mixed = query("EjEmPlO.CoM")
        val hit = assertNotNull(cache.get(mixed))
        assertContentEquals(mixed.copyOfRange(12, 12 + name("ejemplo.com").size), hit.copyOfRange(12, 12 + name("ejemplo.com").size))
    }

    @Test
    fun `no toca el campo del OPT al bajar los TTL`() {
        val q = query("ejemplo.com")
        val stored = response(q, answer(60))
        cache.put(q, stored)
        now += 10_000
        val hit = assertNotNull(cache.get(q))
        assertContentEquals(stored.copyOfRange(stored.size - 11, stored.size), hit.copyOfRange(hit.size - 11, hit.size))
    }

    @Test
    fun `expulsa la entrada menos usada al llenarse`() {
        for (host in listOf("a.com", "b.com", "c.com")) query(host).let { cache.put(it, response(it, answer(60))) }
        assertNotNull(cache.get(query("a.com")))                           // a pasa a ser la más reciente
        query("d.com").let { cache.put(it, response(it, answer(60))) }
        assertEquals(3, cache.size)
        assertNull(cache.get(query("b.com")))
        assertNotNull(cache.get(query("a.com")))
    }

    @Test
    fun `ignora paquetes rotos sin lanzar`() {
        val q = query("ejemplo.com")
        val good = response(q, answer(60))
        for (cut in 0 until good.size) cache.put(q, good.copyOf(cut))
        for (cut in 0 until q.size) cache.get(q.copyOf(cut))
    }
}
