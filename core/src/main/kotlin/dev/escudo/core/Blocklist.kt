package dev.escudo.core

import java.security.MessageDigest

/**
 * Lista de dominios bloqueados. Bloquear "malo.com" también bloquea "pago.malo.com".
 * Guarda un hash de 64 bits por dominio (8 bytes), para que cientos de miles quepan en un teléfono.
 */
class Blocklist private constructor(private val hashes: LongArray) {

    constructor(domains: Collection<String>) : this(hashAll(domains.asSequence().map(::normalize)))

    val size: Int get() = hashes.size

    fun matches(host: String): Boolean {
        val digest = sha256()
        var candidate = normalize(host)
        while (candidate.isNotEmpty()) {
            if (hashes.binarySearch(digest.hash(candidate)) >= 0) return true
            val dot = candidate.indexOf('.')
            if (dot < 0) return false
            candidate = candidate.substring(dot + 1)
        }
        return false
    }

    companion object {
        private val whitespace = Regex("\\s+")
        private val domainPattern = Regex("[a-z0-9_-]+(\\.[a-z0-9_-]+)+")

        /**
         * Plataformas compartidas: una entrada EXACTA con estos nombres se ignora al cargar listas
         * externas, porque bloquearía a millones de sitios legítimos. Sus subdominios sí se bloquean.
         */
        private val sharedPlatforms = setOf(
            "google.com", "docs.google.com", "sites.google.com", "drive.google.com", "forms.gle",
            "gstatic.com", "googleapis.com", "android.com", "apple.com", "icloud.com",
            "microsoft.com", "live.com", "office.com", "facebook.com", "instagram.com",
            "whatsapp.com", "whatsapp.net", "youtube.com", "github.com", "github.io",
            "githubusercontent.com", "gitlab.io", "pages.dev", "workers.dev", "vercel.app",
            "netlify.app", "web.app", "firebaseapp.com", "weebly.com", "weeblysite.com",
            "000webhostapp.com", "cloudfront.net", "amazonaws.com", "dropbox.com",
        )

        /** Un dominio por línea o formato hosts ("0.0.0.0 dominio"); "#" inicia un comentario. */
        fun parseLines(lines: Sequence<String>): Sequence<String> = lines
            .map { it.substringBefore('#').trim() }
            .filter { it.isNotEmpty() }
            .map { normalize(it.split(whitespace).last()) }
            .filter { it.length <= 253 && domainPattern.matches(it) }

        fun fromLines(lines: Sequence<String>): Blocklist = Blocklist(hashAll(parseLines(lines)))

        /** Como [parseLines], pero para listas de terceros: descarta las plataformas compartidas. */
        fun parseExternal(lines: Sequence<String>): Sequence<String> =
            parseLines(lines).filter { it !in sharedPlatforms }

        /** Une varios orígenes de dominios ya parseados. */
        fun build(domains: Sequence<String>): Blocklist = Blocklist(hashAll(domains))

        private fun normalize(domain: String) = domain.trim().trimEnd('.').lowercase()

        private fun sha256() = MessageDigest.getInstance("SHA-256")

        private fun MessageDigest.hash(text: String): Long {
            val bytes = digest(text.toByteArray(Charsets.UTF_8))
            var value = 0L
            for (i in 0 until 8) value = (value shl 8) or (bytes[i].toLong() and 0xFF)
            return value
        }

        private fun hashAll(domains: Sequence<String>): LongArray {
            val digest = sha256()
            var array = LongArray(1024)
            var count = 0
            for (domain in domains) {
                if (domain.isEmpty()) continue
                if (count == array.size) array = array.copyOf(count * 2)
                array[count++] = digest.hash(domain)
            }
            array.sort(0, count)
            var unique = 0
            for (i in 0 until count) {
                if (unique == 0 || array[i] != array[unique - 1]) array[unique++] = array[i]
            }
            return array.copyOf(unique)
        }
    }
}
