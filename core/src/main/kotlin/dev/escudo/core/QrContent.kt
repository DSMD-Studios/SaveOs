package dev.escudo.core

import java.net.IDN
import java.util.Base64

/** Qué contiene un QR (o un texto compartido). */
sealed interface QrContent {
    /** @param url dirección con esquema; [warnings] son trucos visibles en la propia dirección. */
    data class Link(val url: String, val host: String, val warnings: List<String>) : QrContent

    /**
     * QR de pago en formato EMVCo. [intact] indica solo que no está corrupto, no que sea legítimo.
     * [links] son enlaces escondidos en cualquier campo: un QR de pago normal casi nunca los lleva.
     */
    data class Payment(
        val merchant: String?,
        val city: String?,
        val country: String?,
        val currency: String?,
        val amount: String?,
        val intact: Boolean,
        val links: List<Link> = emptyList(),
        /** Datos de la cuenta que cobra (campos 02-51, tal cual); no incluye el monto. Sirve para la huella. */
        val account: String? = null,
    ) : QrContent

    /**
     * QR de pago con formato propio y datos que parecen firmados o cifrados (como los de Yape):
     * `base64 | base64`, sin texto legible. No se puede saber a quién paga; solo se reconoce la forma.
     */
    data class Opaque(val dataBytes: Int, val tokenBytes: Int) : QrContent

    enum class Severity { INFO, CAUTION, DANGER }

    /** QR que pide al teléfono hacer algo que no es abrir una web: llamar, escribir, conectarse a una red... */
    data class Action(
        val title: String,
        val detail: String,
        val severity: Severity,
        val links: List<Link> = emptyList(),
    ) : QrContent

    /** Cualquier otra cosa: no se puede verificar. [links] son los enlaces que se encontraron dentro. */
    data class Other(val text: String, val links: List<Link> = emptyList()) : QrContent

    companion object {
        private val webLink = Regex("(?i)\\b(https?://|www\\.)\\S+")
        private val scheme = Regex("^([a-z][a-z0-9+.-]{1,30}):")
        private val opaquePattern = Regex("^([A-Za-z0-9+/]{80,}={0,2})\\|([A-Za-z0-9+/]{8,}={0,2})$")
        private val base64Part = Regex("^[A-Za-z0-9+/_-]{16,}={0,2}$")
        private val insideLink = Regex("(?i)(https?://|https?%3a%2f%2f)")
        private val hexHost = Regex("^0x[0-9a-f]+(\\.0x[0-9a-f]+)*$")
        private val shorteners = setOf(
            "bit.ly", "tinyurl.com", "t.co", "goo.gl", "cutt.ly", "is.gd", "rebrand.ly", "shorturl.at",
            "ow.ly", "buff.ly", "t.ly", "rb.gy", "qrco.de", "q-r.to",
        )
        private const val MAX_LINKS = 5

        fun parse(raw: String): QrContent {
            val text = raw.trim()
            payment(text)?.let { return it }
            opaque(text)?.let { return it }
            if (text.none { it.isWhitespace() }) link(text)?.let { return it }
            action(text)?.let { return it }
            return Other(text, (allLinks(text) + decodedLinks(text)).distinctBy { it.host }.take(MAX_LINKS))
        }

        /** Primer enlace web dentro de un texto compartido (por ejemplo, un mensaje). */
        fun findLink(text: String): Link? = webLink.find(text)?.let { link(clean(it.value)) }

        /** Todos los enlaces web de un texto, sin repetir destino. */
        fun allLinks(text: String): List<Link> =
            webLink.findAll(text).mapNotNull { link(clean(it.value)) }.distinctBy { it.host }.take(MAX_LINKS).toList()

        private fun clean(url: String) = url.trimEnd('.', ',', ')', '"')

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
            val afterHost = url.substringAfter("://").drop(authority.length)

            val warnings = buildList {
                if ('@' in authority) add("La dirección esconde el destino real detrás de una \"@\".")
                if (host.startsWith("[") || host.all { it.isDigit() || it == '.' } || hexHost.matches(host)) {
                    add("Apunta a un número IP, no a un nombre de sitio.")
                }
                if (host in shorteners) add("Es un acortador: no se ve a dónde lleva realmente.")
                if (url.startsWith("http://", true)) add("No usa conexión segura (https).")
                FreeHosting.platform(host)?.let {
                    add("Es un sitio alojado gratis en $it: cualquiera puede publicar ahí; no es una empresa ni un banco.")
                }
                if (insideLink.containsMatchIn(afterHost)) {
                    add("Lleva otra dirección dentro: puede redirigirte a un sitio distinto.")
                }
            }
            return Link(url, host, warnings)
        }

        // --- Formato propio y opaco (Yape) ---------------------------------------------------------

        private fun opaque(text: String): Opaque? {
            val match = opaquePattern.matchEntire(text) ?: return null
            return try {
                val data = Base64.getDecoder().decode(match.groupValues[1])
                val token = Base64.getDecoder().decode(match.groupValues[2])
                // Datos firmados o cifrados parecen ruido; si en su mayoría son texto, no es lo que parece.
                val looksRandom = printableRatio(data) < 0.7
                if (looksRandom && data.size >= 60 && token.size in 6..128) Opaque(data.size, token.size) else null
            } catch (e: IllegalArgumentException) {
                null
            }
        }

        private fun printableRatio(bytes: ByteArray): Double =
            if (bytes.isEmpty()) 0.0 else bytes.count { it in 32..126 || it.toInt() == 10 || it.toInt() == 13 } / bytes.size.toDouble()

        /** Enlaces escondidos en datos codificados en base64 ("aHR0cHM6Ly9..." es "https://..."). */
        private fun decodedLinks(text: String): List<Link> {
            if (text.length < 20 || text.any { it.isWhitespace() }) return emptyList()
            val found = mutableListOf<Link>()
            for (part in text.split('|')) {
                if (!base64Part.matches(part)) continue
                val bytes = decodeBase64(part) ?: continue
                if (printableRatio(bytes) < 0.9) continue
                for (link in allLinks(String(bytes, Charsets.UTF_8))) {
                    found += link.copy(warnings = link.warnings + "Estaba escondido dentro de datos codificados.")
                }
            }
            return found
        }

        private fun decodeBase64(part: String): ByteArray? {
            val padded = part.trimEnd('=').let { it + "=".repeat((4 - it.length % 4) % 4) }
            return try {
                Base64.getDecoder().decode(padded)
            } catch (e: IllegalArgumentException) {
                try {
                    Base64.getUrlDecoder().decode(padded)
                } catch (e2: IllegalArgumentException) {
                    null
                }
            }
        }

        // --- Acciones que no son abrir una web -------------------------------------------------------

        private fun action(text: String): Action? {
            val lower = text.lowercase()
            val name = scheme.find(lower)?.groupValues?.get(1) ?: return null
            val rest = text.substring(name.length + 1)
            return when (name) {
                "http", "https" -> null
                "javascript", "vbscript", "data", "file", "blob" -> Action(
                    "Intenta ejecutar código o leer datos del teléfono",
                    "Esto no es una dirección web. Ningún QR de pago ni de tienda necesita hacerlo.",
                    Severity.DANGER,
                )
                "intent", "android-app" -> Action(
                    "Intenta abrir una app o una pantalla interna del teléfono",
                    "Los QR normales no lo necesitan. Se usa para forzar instalaciones o abrir apps sin que lo notes.",
                    Severity.DANGER,
                )
                "market" -> Action(
                    "Abre la tienda de apps",
                    "Pide instalar o actualizar una app. Instala solo apps de empresas que conozcas.",
                    Severity.CAUTION,
                )
                "tel" -> phoneAction(rest)
                "sms", "smsto", "mms", "mmsto" -> smsAction(rest)
                "mailto" -> Action(
                    "Prepara un correo para ${rest.substringBefore('?').ifBlank { "(sin destinatario)" }}",
                    "No se envía solo, pero revisa a quién y qué dice antes de enviarlo.",
                    Severity.CAUTION,
                )
                "wifi" -> wifiAction(rest)
                "begin", "mecard" -> if (name == "mecard" || lower.startsWith("begin:vcard")) {
                    Action(
                        "Agrega un contacto",
                        "Revisa el nombre, los números y las direcciones antes de guardarlo.",
                        Severity.CAUTION,
                        allLinks(text),
                    )
                } else {
                    null
                }
                "bitcoin", "ethereum", "litecoin", "monero", "tron", "solana" -> Action(
                    "Es un pago en criptomonedas",
                    "Una transferencia en criptomonedas no se puede revertir ni reclamar al banco.",
                    Severity.CAUTION,
                )
                "geo" -> Action("Muestra una ubicación en el mapa", "Solo abre un mapa; no hace nada más.", Severity.INFO)
                else -> if ("://" in text && text.none { it.isWhitespace() }) {
                    Action(
                        "Abre otra aplicación ($name)",
                        "Las direcciones que no son web abren apps instaladas. Ábrelo solo si conoces esa app.",
                        Severity.CAUTION,
                    )
                } else {
                    null
                }
            }
        }

        private fun phoneAction(rest: String): Action {
            val number = rest.substringBefore('?')
            val ussd = '*' in number || '#' in number || number.lowercase().let { "%23" in it || "%2a" in it }
            if (ussd) {
                return Action(
                    "Marca un código de servicio ($number)",
                    "Los códigos con * o # pueden transferir saldo o cambiar ajustes de tu línea. No lo marques.",
                    Severity.DANGER,
                )
            }
            return Action("Prepara una llamada a $number", shortCodeNote(number) ?: "No llama sola, pero revisa el número.", Severity.CAUTION)
        }

        private fun smsAction(rest: String): Action {
            val number = rest.takeWhile { it != ':' && it != '?' && it != ',' && it != ';' }
            return Action(
                "Prepara un mensaje de texto a $number",
                shortCodeNote(number) ?: "No se envía solo, pero revisa a quién y qué dice antes de enviarlo.",
                Severity.CAUTION,
            )
        }

        /** Los números cortos (de 6 cifras o menos) suelen ser de servicios que cobran. */
        private fun shortCodeNote(number: String): String? =
            if (number.count { it.isDigit() } in 1..6) "Es un número corto: puede suscribirte a servicios de pago." else null

        private fun wifiAction(rest: String): Action {
            val fields = Regex("(?<!\\\\);").split(rest)
            fun field(key: String) = fields.firstOrNull { it.startsWith("$key:") }?.substring(key.length + 1)
            val ssid = field("S")?.replace("\\;", ";")?.ifBlank { null } ?: "(sin nombre)"
            val open = field("T").let { it == null || it.equals("nopass", true) }
            val detail = if (open) {
                "Es una red abierta: cualquiera cerca podría ver lo que haces. Conéctate solo si es del local."
            } else {
                "Conéctate solo si sabes que esa red es del local: una red falsa puede espiarte."
            }
            return Action("Conecta el teléfono a la red «$ssid»", detail, Severity.CAUTION)
        }

        // --- EMVCo ------------------------------------------------------------------------------------

        /** EMVCo: campos "id(2) longitud(2) valor"; empieza por "000201" y termina en el CRC (63). */
        private fun payment(text: String): Payment? {
            if (!text.startsWith("000201")) return null
            val list = tlv(text) ?: return null
            val fields = list.toMap()
            val declared = fields["63"]
            val intact = declared != null && text.endsWith("6304$declared") &&
                declared.equals(crc16(text.dropLast(declared.length)), ignoreCase = true)
            val currency = when (fields["53"]) {
                "068" -> "BOB (bolivianos)"
                "840" -> "USD (dólares)"
                else -> fields["53"]
            }
            val links = leaves(list).flatMap { allLinks(it) }.distinctBy { it.host }.take(MAX_LINKS)
            val account = list.filter { it.first.toInt() in 2..51 }.joinToString("|") { it.first + it.second }.ifEmpty { null }
            return Payment(fields["59"], fields["60"], fields["58"], currency, fields["54"], intact, links, account)
        }

        /** Lista de pares (id, valor), o null si no es una secuencia TLV completa y válida. */
        private fun tlv(text: String): List<Pair<String, String>>? {
            val out = mutableListOf<Pair<String, String>>()
            var position = 0
            while (position < text.length) {
                if (position + 4 > text.length) return null
                val id = text.substring(position, position + 2)
                if (!id.all { it.isDigit() }) return null
                val length = text.substring(position + 2, position + 4).toIntOrNull() ?: return null
                val end = position + 4 + length
                if (length < 0 || end > text.length) return null
                out += id to text.substring(position + 4, end)
                position = end
            }
            return out
        }

        /** Valores finales de todos los campos, entrando en las plantillas anidadas (26-51, 62...). */
        private fun leaves(fields: List<Pair<String, String>>, depth: Int = 0): List<String> =
            fields.flatMap { (id, value) ->
                val nested = if (depth < 3 && id != "63") tlv(value) else null
                if (!nested.isNullOrEmpty()) leaves(nested, depth + 1) else listOf(value)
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
