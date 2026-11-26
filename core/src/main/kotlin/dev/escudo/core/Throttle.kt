package dev.escudo.core

/**
 * Deja pasar un mismo valor como mucho una vez cada [windowMs]. Un solo acceso genera varias
 * consultas DNS (A, AAAA, HTTPS, reintentos) y no deben producir varios avisos.
 */
class Throttle(private val windowMs: Long, private val capacity: Int = 500) {
    private val last = object : LinkedHashMap<String, Long>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > capacity
    }

    @Synchronized
    fun tryAcquire(key: String, now: Long): Boolean {
        val previous = last[key]
        if (previous != null && now - previous < windowMs) return false
        last[key] = now
        return true
    }

    @Synchronized
    fun forget(key: String) {
        last.remove(key)
    }
}
