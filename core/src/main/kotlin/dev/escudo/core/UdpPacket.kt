package dev.escudo.core

/** Datagrama UDP sobre IPv4, tal como llega por la interfaz TUN. */
class UdpPacket(
    val sourceAddress: ByteArray,
    val destinationAddress: ByteArray,
    val sourcePort: Int,
    val destinationPort: Int,
    val payload: ByteArray,
) {
    /** Construye el paquete IPv4 de respuesta: invierte direcciones y puertos. */
    fun buildReply(replyPayload: ByteArray): ByteArray {
        val udpLength = UDP_HEADER + replyPayload.size
        val total = IP_HEADER + udpLength
        require(total <= 0xFFFF) { "Respuesta demasiado grande para IPv4" }

        val out = ByteArray(total)
        out[0] = 0x45                                   // IPv4, cabecera de 20 bytes
        out.putShort(2, total)
        out[8] = 64                                     // TTL
        out[9] = PROTOCOL_UDP.toByte()
        destinationAddress.copyInto(out, 12)
        sourceAddress.copyInto(out, 16)
        out.putShort(10, checksum(out, 0, IP_HEADER))

        out.putShort(IP_HEADER, destinationPort)
        out.putShort(IP_HEADER + 2, sourcePort)
        out.putShort(IP_HEADER + 4, udpLength)
        replyPayload.copyInto(out, IP_HEADER + UDP_HEADER)

        // Pseudo-cabecera: direcciones (ya en 12..19), protocolo y longitud UDP.
        val addressSum = sum(out, 12, 8)
        val udpChecksum = checksum(out, IP_HEADER, udpLength, addressSum + PROTOCOL_UDP + udpLength)
        out.putShort(IP_HEADER + 6, if (udpChecksum == 0) 0xFFFF else udpChecksum)
        return out
    }

    companion object {
        private const val IP_HEADER = 20
        private const val UDP_HEADER = 8
        private const val PROTOCOL_UDP = 17

        /** @return null si no es un datagrama UDP/IPv4 completo (otros protocolos, IPv6, fragmentos). */
        fun parse(buffer: ByteArray, length: Int = buffer.size): UdpPacket? {
            if (length < IP_HEADER + UDP_HEADER || length > buffer.size) return null
            if ((buffer[0].toInt() and 0xF0) != 0x40) return null
            val headerLength = (buffer[0].toInt() and 0x0F) * 4
            val total = buffer.getShortAt(2)
            if (headerLength < IP_HEADER || total > length || total < headerLength + UDP_HEADER) return null
            if ((buffer.getShortAt(6) and 0x3FFF) != 0) return null   // fragmentado
            if (buffer[9].toInt() != PROTOCOL_UDP) return null

            val udpLength = buffer.getShortAt(headerLength + 4)
            if (udpLength < UDP_HEADER || headerLength + udpLength > total) return null
            return UdpPacket(
                sourceAddress = buffer.copyOfRange(12, 16),
                destinationAddress = buffer.copyOfRange(16, 20),
                sourcePort = buffer.getShortAt(headerLength),
                destinationPort = buffer.getShortAt(headerLength + 2),
                payload = buffer.copyOfRange(headerLength + UDP_HEADER, headerLength + udpLength),
            )
        }

        private fun ByteArray.getShortAt(offset: Int): Int =
            ((this[offset].toInt() and 0xFF) shl 8) or (this[offset + 1].toInt() and 0xFF)

        private fun ByteArray.putShort(offset: Int, value: Int) {
            this[offset] = (value shr 8).toByte()
            this[offset + 1] = value.toByte()
        }

        private fun sum(data: ByteArray, offset: Int, length: Int): Int {
            var total = 0
            var i = 0
            while (i < length) {
                val high = data[offset + i].toInt() and 0xFF
                val low = if (i + 1 < length) data[offset + i + 1].toInt() and 0xFF else 0
                total += (high shl 8) or low
                i += 2
            }
            return total
        }

        /** Suma en complemento a uno (RFC 1071). */
        internal fun checksum(data: ByteArray, offset: Int, length: Int, initial: Int = 0): Int {
            var total = initial + sum(data, offset, length)
            while (total shr 16 != 0) total = (total and 0xFFFF) + (total shr 16)
            return total.inv() and 0xFFFF
        }
    }
}
