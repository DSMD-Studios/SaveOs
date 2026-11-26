package dev.escudo.core

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class PacketTest {
    private val client = byteArrayOf(10, 111, 0, 1)
    private val server = byteArrayOf(10, 111, 0, 2)

    /** Consulta A de "a.com" con un registro OPT (EDNS) al final, como las reales. */
    private val query = byteArrayOf(
        0x12, 0x34, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 1,
        1, 'a'.code.toByte(), 3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0, 0, 1, 0, 1,
        0, 0, 41, 0x10, 0, 0, 0, 0, 0, 0, 0,
    )

    /** buildReply invierte los extremos, así que parte del paquete en sentido contrario. */
    private fun datagram(payload: ByteArray): ByteArray =
        UdpPacket(server, client, 53, 40000, ByteArray(0)).buildReply(payload)

    @Test
    fun `ida y vuelta de un datagrama`() {
        val parsed = assertNotNull(UdpPacket.parse(datagram(query)))
        assertContentEquals(client, parsed.sourceAddress)
        assertContentEquals(server, parsed.destinationAddress)
        assertEquals(40000, parsed.sourcePort)
        assertEquals(53, parsed.destinationPort)
        assertContentEquals(query, parsed.payload)
    }

    @Test
    fun `los checksums de la respuesta son validos`() {
        val bytes = datagram(byteArrayOf(1, 2, 3))          // longitud impar
        assertEquals(0, UdpPacket.checksum(bytes, 0, 20))
        val udpLength = bytes.size - 20
        var pseudo = 17 + udpLength
        for (i in 12 until 20 step 2) {
            pseudo += ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)
        }
        assertEquals(0, UdpPacket.checksum(bytes, 20, udpLength, pseudo))
    }

    @Test
    fun `ignora lo que no es UDP IPv4 completo`() {
        val valid = datagram(query)
        assertNull(UdpPacket.parse(valid, valid.size - 1))
        assertNull(UdpPacket.parse(valid.copyOf().also { it[0] = 0x60 }))   // IPv6
        assertNull(UdpPacket.parse(valid.copyOf().also { it[9] = 6 }))      // TCP
        assertNull(UdpPacket.parse(valid.copyOf().also { it[6] = 0x20 }))   // fragmento
        assertNull(UdpPacket.parse(ByteArray(10)))
    }

    @Test
    fun `NXDOMAIN conserva id y pregunta y descarta EDNS`() {
        val response = assertNotNull(DnsResponse.error(query, DnsResponse.NAME_ERROR))
        assertEquals(23, response.size)
        assertContentEquals(query.copyOfRange(0, 2), response.copyOfRange(0, 2))
        assertContentEquals(query.copyOfRange(12, 23), response.copyOfRange(12, 23))
        assertEquals(0x81, response[2].toInt() and 0xFF)
        assertEquals(0x83, response[3].toInt() and 0xFF)
        assertEquals(0, response[11].toInt())
    }

    @Test
    fun `no responde a consultas truncadas`() {
        assertNull(DnsResponse.error(query.copyOf(20), DnsResponse.NAME_ERROR))
    }

    @Test
    fun `carga listas en formato simple y hosts`() {
        val list = Blocklist.fromLines(
            sequenceOf("# comentario", "", "malo.com", "0.0.0.0 estafa.net # nota")
        )
        assertEquals(2, list.size)
        assertEquals(true, list.matches("www.estafa.net"))
    }
}
