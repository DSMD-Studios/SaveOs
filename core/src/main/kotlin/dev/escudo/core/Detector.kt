package dev.escudo.core

enum class Verdict { ALLOW, SUSPICIOUS, BLOCK }

data class Decision(val host: String, val verdict: Verdict, val reason: String)

/** Combina excepciones, lista de bloqueo y heurísticas simples. Todo local, sin red. */
class Detector(
    private val blocklist: Blocklist,
    private val allowList: AllowList = AllowList(),
    private val clock: () -> Long = System::currentTimeMillis,
) {

    fun evaluate(host: String): Decision {
        val h = host.trim().trimEnd('.').lowercase()
        if (allowList.isAllowed(h, clock())) return Decision(h, Verdict.ALLOW, "Permitido por el usuario")
        if (blocklist.matches(h)) return Decision(h, Verdict.BLOCK, "En lista de bloqueo")
        if (h.split('.').any { it.startsWith("xn--") }) {
            return Decision(h, Verdict.SUSPICIOUS, "Dominio punycode (posible suplantación visual)")
        }
        return Decision(h, Verdict.ALLOW, "Sin coincidencias")
    }
}
