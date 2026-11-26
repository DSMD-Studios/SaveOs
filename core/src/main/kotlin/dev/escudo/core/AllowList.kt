package dev.escudo.core

import java.util.concurrent.ConcurrentHashMap

/** Excepciones del usuario. Permitir "a.com" permite también sus subdominios, no sus dominios padre. */
class AllowList(initial: Map<String, Long> = emptyMap()) {
    private val expirations = ConcurrentHashMap<String, Long>(initial)

    /** @param until instante (ms) en que caduca; [FOREVER] para no caducar. */
    fun allow(host: String, until: Long) {
        expirations[normalize(host)] = until
    }

    fun remove(host: String) {
        expirations.remove(normalize(host))
    }

    fun isAllowed(host: String, now: Long): Boolean {
        var candidate = normalize(host)
        while (candidate.isNotEmpty()) {
            val until = expirations[candidate]
            if (until != null && now < until) return true
            val dot = candidate.indexOf('.')
            if (dot < 0) return false
            candidate = candidate.substring(dot + 1)
        }
        return false
    }

    /** Excepciones vigentes (dominio -> caducidad). */
    fun active(now: Long): Map<String, Long> = expirations.filterValues { now < it }.toSortedMap()

    private fun normalize(host: String) = host.trim().trimEnd('.').lowercase()

    companion object {
        const val FOREVER = Long.MAX_VALUE
    }
}
