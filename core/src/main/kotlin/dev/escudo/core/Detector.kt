package dev.escudo.core

enum class Verdict { ALLOW, SUSPICIOUS, BLOCK }

data class Decision(val host: String, val verdict: Verdict, val reason: String)

/**
 * Orden de decisión: excepciones del usuario, dominios oficiales, lista de bloqueo, imitaciones y
 * punycode. Todo local, sin red.
 */
class Detector(
    private val blocklist: Blocklist,
    private val allowList: AllowList = AllowList(),
    private val impersonation: Impersonation = Impersonation(),
    private val clock: () -> Long = System::currentTimeMillis,
) {

    fun evaluate(host: String): Decision {
        val h = host.trim().trimEnd('.').lowercase()
        if (allowList.isAllowed(h, clock())) return Decision(h, Verdict.ALLOW, "Permitido por el usuario")
        if (impersonation.isOfficial(h)) return Decision(h, Verdict.ALLOW, "Dominio oficial")
        if (blocklist.matches(h)) return Decision(h, Verdict.BLOCK, "Aparece en una lista de amenazas")
        impersonation.check(h)?.let { return it }
        if (h.split('.').any { it.startsWith("xn--") }) return evaluateInternational(h)
        return Decision(h, Verdict.ALLOW, "Sin coincidencias")
    }

    /** Un dominio con tildes es normal; se avisa si mezcla alfabetos o imita a una entidad sin los acentos. */
    private fun evaluateInternational(h: String): Decision {
        val unicode = Homograph.decode(h)
            ?: return Decision(h, Verdict.SUSPICIOUS, "Dominio internacional que no se pudo interpretar")
        Homograph.suspicion(unicode)?.let { return Decision(h, Verdict.SUSPICIOUS, it) }
        val folded = Homograph.fold(unicode)
        if (folded != unicode) impersonation.check(folded)?.let { return Decision(h, Verdict.SUSPICIOUS, it.reason) }
        return Decision(h, Verdict.ALLOW, "Dominio internacional sin señales de suplantación")
    }
}
