package dev.escudo.core

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DnsFilterTest {
    private fun u16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
    private fun name(host: String) =
        host.split('.').flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() }.toByteArray() + 0

    private fun query(host: String) = u16(0x1234) + byteArrayOf(1, 0) + u16(1) + u16(0) + u16(0) + u16(0) + name(host) + u16(1) + u16(1)

    /** Respuesta con un A de TTL 60 y, si se pide, un CNAME antes. */
    private fun response(query: ByteArray, cname: String? = null): ByteArray {
        val end = DnsParser.skipName(query, 12)!! + 4
        fun record(type: Int, data: ByteArray) = byteArrayOf(0xC0.toByte(), 12) + u16(type) + u16(1) + byteArrayOf(0, 0, 0, 60) + u16(data.size) + data
        val records = (if (cname != null) record(5, name(cname)) else ByteArray(0)) + record(1, byteArrayOf(1, 2, 3, 4))
        return query.copyOfRange(0, 2) + byteArrayOf(0x81.toByte(), 0x80.toByte()) + u16(1) + u16(if (cname != null) 2 else 1) + u16(0) + u16(0) +
            query.copyOfRange(12, end) + records
    }

    private var upstreamCalls = 0
    private var upstreamFails = false
    private var cname: String? = null
    private val errors = mutableListOf<IOException>()

    private val filter = DnsFilter(DnsCache(), { q ->
        upstreamCalls++
        if (upstreamFails) throw IOException("sin red")
        response(q, cname)
    }, { errors += it })

    private fun rcode(answer: ByteArray) = answer[3].toInt() and 0x0F

    @Test
    fun `un dominio de la lista recibe NXDOMAIN sin consultar afuera`() {
        val detector = Detector(Blocklist(listOf("malo.com")))
        val outcome = filter.handle(query("login.malo.com"), detector)
        assertEquals(DnsResponse.NAME_ERROR, rcode(assertNotNull(outcome.answer)))
        assertEquals(Verdict.BLOCK, outcome.flagged?.verdict)
        assertEquals(0, upstreamCalls)
    }

    @Test
    fun `un dominio normal se resuelve y no se avisa`() {
        val q = query("ejemplo.org")
        val outcome = filter.handle(q, Detector(Blocklist(listOf("malo.com"))))
        assertContentEquals(response(q), outcome.answer)
        assertNull(outcome.flagged)
    }

    @Test
    fun `un dominio sospechoso se resuelve pero se avisa`() {
        val outcome = filter.handle(query("asfi-renta.com"), Detector(Blocklist(emptyList())))
        assertEquals(DnsResponse.NAME_ERROR.let { 0 }, rcode(assertNotNull(outcome.answer)))
        assertEquals(Verdict.SUSPICIOUS, outcome.flagged?.verdict)
        assertEquals(1, upstreamCalls)
    }

    @Test
    fun `la segunda consulta sale de la cache`() {
        val detector = Detector(Blocklist(emptyList()))
        filter.handle(query("ejemplo.org"), detector)
        filter.handle(query("ejemplo.org"), detector)
        assertEquals(1, upstreamCalls)
    }

    @Test
    fun `una lista nueva bloquea aunque la respuesta este en cache`() {
        filter.handle(query("ejemplo.org"), Detector(Blocklist(emptyList())))
        val outcome = filter.handle(query("ejemplo.org"), Detector(Blocklist(listOf("ejemplo.org"))))
        assertEquals(DnsResponse.NAME_ERROR, rcode(assertNotNull(outcome.answer)))
        assertEquals(Verdict.BLOCK, outcome.flagged?.verdict)
    }

    @Test
    fun `una excepcion del usuario se aplica aunque la respuesta este en cache`() {
        val allow = AllowList()
        val detector = Detector(Blocklist(listOf("malo.com")), allow)
        assertEquals(DnsResponse.NAME_ERROR, rcode(assertNotNull(filter.handle(query("www.malo.com"), detector).answer)))
        allow.allow("www.malo.com", AllowList.FOREVER)
        val outcome = filter.handle(query("www.malo.com"), detector)
        assertEquals(0, rcode(assertNotNull(outcome.answer)))
        assertNull(outcome.flagged)
    }

    @Test
    fun `un alias bloqueado da NXDOMAIN y avisa, tambien desde la cache`() {
        cname = "cdn.malo.com"
        val detector = Detector(Blocklist(listOf("malo.com")))
        repeat(2) {
            val outcome = filter.handle(query("limpio.org"), detector)
            assertEquals(DnsResponse.NAME_ERROR, rcode(assertNotNull(outcome.answer)))
            assertEquals(Verdict.BLOCK, outcome.flagged?.verdict)
            assertEquals("limpio.org", outcome.flagged?.host)
        }
        assertEquals(1, upstreamCalls)
    }

    @Test
    fun `si falla el DNS cifrado responde SERVFAIL y lo registra`() {
        upstreamFails = true
        val outcome = filter.handle(query("ejemplo.org"), Detector(Blocklist(emptyList())))
        assertEquals(DnsResponse.SERVER_FAILURE, rcode(assertNotNull(outcome.answer)))
        assertNull(outcome.flagged)
        assertEquals(1, errors.size)
    }

    @Test
    fun `una consulta invalida no se contesta`() {
        val outcome = filter.handle(ByteArray(5), Detector(Blocklist(emptyList())))
        assertNull(outcome.answer)
        assertNull(outcome.flagged)
        assertEquals(0, upstreamCalls)
    }
}
