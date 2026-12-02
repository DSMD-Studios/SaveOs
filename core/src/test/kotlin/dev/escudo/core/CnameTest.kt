package dev.escudo.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CnameTest {

    private fun name(vararg labels: String): ByteArray =
        labels.flatMap { listOf(it.length.toByte()) + it.toByteArray().toList() }.toByteArray() + 0

    private fun record(owner: ByteArray, type: Int, data: ByteArray): ByteArray =
        owner + byteArrayOf((type shr 8).toByte(), type.toByte(), 0, 1, 0, 0, 0, 60,
            (data.size shr 8).toByte(), data.size.toByte()) + data

    /** Respuesta a "a.com" con los registros dados; el nombre de la pregunta empieza en el byte 12. */
    private fun response(vararg records: ByteArray): ByteArray {
        val header = byteArrayOf(0x12, 0x34, 0x81.toByte(), 0x80.toByte(), 0, 1, 0, records.size.toByte(), 0, 0, 0, 0)
        return header + name("a", "com") + byteArrayOf(0, 1, 0, 1) + records.reduce { acc, r -> acc + r }
    }

    private val pointerToQuestion = byteArrayOf(0xC0.toByte(), 12)

    @Test
    fun `lee un CNAME con el destino sin comprimir`() {
        val packet = response(record(pointerToQuestion, 5, name("Cdn", "Malo", "com")))
        assertEquals(listOf("cdn.malo.com"), DnsParser.parseCnames(packet))
    }

    @Test
    fun `lee un CNAME cuyo destino usa un puntero de compresion`() {
        // "www" + puntero a "a.com" de la pregunta
        val data = byteArrayOf(3, 'w'.code.toByte(), 'w'.code.toByte(), 'w'.code.toByte(), 0xC0.toByte(), 12)
        assertEquals(listOf("www.a.com"), DnsParser.parseCnames(response(record(pointerToQuestion, 5, data))))
    }

    @Test
    fun `encadena varios CNAME y ignora otros tipos`() {
        val packet = response(
            record(pointerToQuestion, 5, name("b", "net")),
            record(name("b", "net"), 5, name("c", "org")),
            record(name("c", "org"), 1, byteArrayOf(1, 2, 3, 4)),
        )
        assertEquals(listOf("b.net", "c.org"), DnsParser.parseCnames(packet))
    }

    @Test
    fun `una consulta o un paquete roto no devuelve nada ni falla`() {
        assertEquals(emptyList(), DnsParser.parseCnames(ByteArray(0)))
        val good = response(record(pointerToQuestion, 5, name("x", "com")))
        assertEquals(emptyList(), DnsParser.parseCnames(good.copyOf().also { it[2] = 0x01 }))   // es una consulta
        for (cut in 0 until good.size) DnsParser.parseCnames(good.copyOf(cut))       // no debe lanzar
    }

    @Test
    fun `un puntero que se apunta a si mismo no cuelga`() {
        // Cabecera (12) + pregunta (11) + dueño (2) + tipo, clase, TTL y longitud (10) = 35: donde empieza este dato.
        val selfPointing = response(record(pointerToQuestion, 5, byteArrayOf(0xC0.toByte(), 35)))
        assertEquals(emptyList(), DnsParser.parseCnames(selfPointing))
    }

    @Test
    fun `bloquea un dominio limpio cuyo alias esta en la lista`() {
        val detector = Detector(Blocklist(listOf("malo.com")))
        val decision = assertNotNull(detector.evaluateAliases("limpio.org", listOf("cdn.otro.net", "x.malo.com")))
        assertEquals(Verdict.BLOCK, decision.verdict)
        assertEquals("limpio.org", decision.host)
        assertNull(detector.evaluateAliases("limpio.org", listOf("cdn.otro.net")))
        assertNull(detector.evaluateAliases("limpio.org", emptyList()))
    }

    @Test
    fun `respeta excepciones del usuario y dominios oficiales`() {
        val allow = AllowList().apply { allow("limpio.org", AllowList.FOREVER) }
        val detector = Detector(Blocklist(listOf("malo.com")), allow)
        assertNull(detector.evaluateAliases("www.limpio.org", listOf("x.malo.com")))
        assertNull(detector.evaluateAliases("www.bcp.com.bo", listOf("x.malo.com")))
    }
}
