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
}
