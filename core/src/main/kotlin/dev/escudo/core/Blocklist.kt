package dev.escudo.core

/** Lista de dominios bloqueados. Bloquear "malo.com" también bloquea "pago.malo.com". */
class Blocklist(domains: Collection<String>) {
    private val entries: Set<String> = domains.map { it.trim().trimEnd('.').lowercase() }
        .filter { it.isNotEmpty() }
        .toSet()

    val size: Int get() = entries.size

    fun matches(host: String): Boolean {
        var candidate = host.trim().trimEnd('.').lowercase()
        while (candidate.isNotEmpty()) {
            if (candidate in entries) return true
            val dot = candidate.indexOf('.')
            if (dot < 0) return false
            candidate = candidate.substring(dot + 1)
        }
        return false
    }

    companion object {
        /** Acepta un dominio por línea o formato hosts ("0.0.0.0 dominio"); "#" inicia un comentario. */
        fun fromLines(lines: Sequence<String>): Blocklist = Blocklist(
            lines.map { it.substringBefore('#').trim() }
                .filter { it.isNotEmpty() }
                .map { it.split(Regex("\\s+")).last() }
                .toList()
        )
    }
}
