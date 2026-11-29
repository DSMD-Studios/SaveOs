package dev.escudo.core

import java.net.IDN

/** Qué contiene un QR (o un texto compartido). */
sealed interface QrContent {
    /** @param url dirección con esquema; [warnings] son trucos visibles en la propia dirección. */
    data class Link(val url: String, val host: String, val warnings: List<String>) : QrContent

    /** QR de pago en formato EMVCo. [intact] indica solo que no está corrupto, no que sea legítimo. */
    data class Payment(
        val merchant: String?,
        val city: String?,
        val country: String?,
        val currency: String?,
        val amount: String?,
        val intact: Boolean,
    ) : QrContent

    /** Cualquier otra cosa: no se puede verificar. */
    data class Other(val text: String) : QrContent

    companion object {
        private val webLink = Regex("(?i)\\b(https?://|www\\.)\\S+")
        private val shorteners = setOf(
            "bit.ly", "tinyurl.com", "t.co", "goo.gl", "cutt.ly", "is.gd", "rebrand.ly", "shorturl.at",
            "ow.ly", "buff.ly", "t.ly", "rb.gy", "qrco.de", "q-r.to",
        )

        fun parse(raw: String): QrContent {
            val text = raw.trim()
            payment(text)?.let { return it }
            if (text.none { it.isWhitespace() }) link(text)?.let { return it }
            return Other(text)
        }

        /** Primer enlace web dentro de un texto compartido (por ejemplo, un mensaje). */
        fun findLink(text: String): Link? = webLink.find(text)?.let { link(it.value.trimEnd('.', ',', ')', '"')) }

        private fun link(text: String): Link? {
            val url = when {
                text.startsWith("http://", true) || text.startsWith("https://", true) -> text
                text.startsWith("www.", true) -> "https://$text"
                else -> return null
            }
            // Los navegadores tratan "\" como "/": hay que cortar igual para ver el destino real.
            val authority = url.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }
            val hostAndPort = authority.substringAfterLast('@')
            val rawHost = if (hostAndPort.startsWith("[")) {
                hostAndPort.substringBefore(']') + "]"
            } else {
                hostAndPort.substringBefore(':')
            }.trimEnd('.').lowercase()
            if (rawHost.isEmpty() || '%' in rawHost) return null
            val host = try {
                IDN.toASCII(rawHost, IDN.ALLOW_UNASSIGNED)
            } catch (e: IllegalArgumentException) {
                return null
            }

            val warnings = buildList {
                if ('@' in authority) add("La dirección esconde el destino real detrás de una \"@\".")
                if (host.startsWith("[") || host.all { it.isDigit() || it == '.' }) {
                    add("Apunta a un número IP, no a un nombre de sitio.")
                }
                if (host in shorteners) add("Es un acortador: no se ve a dónde lleva realmente.")
                if (url.startsWith("http://", true)) add("No usa conexión segura (https).")
            }
            return Link(url, host, warnings)
        }

        /** EMVCo: campos "id(2) longitud(2) valor"; empieza por "000201" y termina en el CRC (63). */
        private fun payment(text: String): Payment? {
            if (!text.startsWith("000201")) return null
            val fields = mutableMapOf<String, String>()
            var position = 0
            while (position < text.length) {
                if (position + 4 > text.length) return null
                val id = text.substring(position, position + 2)
                val length = text.substring(position + 2, position + 4).toIntOrNull() ?: return null
                val end = position + 4 + length
                if (length < 0 || end > text.length) return null
                fields[id] = text.substring(position + 4, end)
                position = end
            }
            val declared = fields["63"]
            val intact = declared != null && text.endsWith("6304$declared") &&
                declared.equals(crc16(text.dropLast(declared.length)), ignoreCase = true)
            val currency = when (fields["53"]) {
                "068" -> "BOB (bolivianos)"
                "840" -> "USD (dólares)"
                else -> fields["53"]
            }
            return Payment(fields["59"], fields["60"], fields["58"], currency, fields["54"], intact)
        }

        /** CRC-16/CCITT-FALSE, en hexadecimal de 4 cifras. */
        internal fun crc16(text: String): String {
            var crc = 0xFFFF
            for (byte in text.toByteArray(Charsets.UTF_8)) {
                crc = crc xor ((byte.toInt() and 0xFF) shl 8)
                repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
                crc = crc and 0xFFFF
            }
            return crc.toString(16).uppercase().padStart(4, '0')
        }
    }
}
