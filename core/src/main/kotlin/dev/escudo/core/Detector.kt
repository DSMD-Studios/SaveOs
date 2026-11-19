package dev.escudo.core

enum class Verdict { ALLOW, SUSPICIOUS, BLOCK }

data class Decision(val host: String, val verdict: Verdict, val reason: String)

/** Combina la lista de bloqueo con heurísticas simples. Todo local, sin red. */
class Detector(private val blocklist: Blocklist) {

    fun evaluate(host: String): Decision {
        val h = host.trim().trimEnd('.').lowercase()
        if (blocklist.matches(h)) return Decision(h, Verdict.BLOCK, "En lista de bloqueo")
        if (h.split('.').any { it.startsWith("xn--") }) {
            return Decision(h, Verdict.SUSPICIOUS, "Dominio punycode (posible suplantación visual)")
        }
        return Decision(h, Verdict.ALLOW, "Sin coincidencias")
    }
}
