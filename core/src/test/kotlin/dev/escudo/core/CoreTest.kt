package dev.escudo.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CoreTest {

    private fun dnsQuery(name: String): ByteArray {
        val header = byteArrayOf(0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0)
        val question = name.split('.').flatMap { label ->
            listOf(label.length.toByte()) + label.toByteArray(Charsets.US_ASCII).toList()
        } + listOf<Byte>(0, 0, 1, 0, 1) // fin de nombre, tipo A, clase IN
        return header + question.toByteArray()
    }

    @Test
    fun `parsea el nombre de una consulta DNS`() {
        assertEquals("pago.ejemplo.com", DnsParser.parseQueryName(dnsQuery("Pago.Ejemplo.com")))
    }

    @Test
    fun `rechaza paquetes invalidos`() {
        assertNull(DnsParser.parseQueryName(ByteArray(5)))
        val truncated = dnsQuery("ejemplo.com").copyOf(14)
        assertNull(DnsParser.parseQueryName(truncated))
    }

    @Test
    fun `la lista bloquea el dominio y sus subdominios`() {
        val list = Blocklist(listOf("malo.com"))
        assertTrue(list.matches("malo.com"))
        assertTrue(list.matches("pago.malo.com"))
        assertFalse(list.matches("nomalo.com"))
        assertFalse(list.matches("com"))
    }

    @Test
    fun `el detector devuelve veredictos`() {
        val detector = Detector(Blocklist(listOf("malo.com")))
        assertEquals(Verdict.BLOCK, detector.evaluate("login.malo.com").verdict)
        assertEquals(Verdict.SUSPICIOUS, detector.evaluate(java.net.IDN.toASCII("pаypal.com")).verdict)
        assertEquals(Verdict.ALLOW, detector.evaluate("example.org").verdict)
    }
}
