package dev.escudo.core

/** Detecta dominios que imitan a las entidades protegidas, aunque no estén en ninguna lista. */
class Impersonation(private val brands: List<Brand> = Brands.all) {

    fun isOfficial(host: String): Boolean =
        brands.any { brand -> brand.domains.any { host == it || host.endsWith(".$it") } }

    /** @return BLOCK para una imitación clara, SUSPICIOUS para un parecido, o null. */
    fun check(host: String): Decision? {
        if (isOfficial(host)) return null
        brands.firstOrNull { brand -> brand.domains.any { embeds(host, it) } }?.let {
            return Decision(host, Verdict.BLOCK, "Imita la dirección oficial de ${it.name}")
        }

        val labels = host.split('.').dropLast(1)                    // sin la terminación
        val tokens = labels.flatMap { it.split('-', '_') }.filter { it.isNotEmpty() }
        val joined = labels.map { it.replace("-", "").replace("_", "") }

        for (brand in brands) {
            val similar = brand.distinctive.any { name -> joined.any { it.contains(name) || looksLike(it, name) } } ||
                brand.ambiguous.any { name -> hasRiskyMention(tokens, name) }
            if (similar) {
                return Decision(host, Verdict.SUSPICIOUS, "Usa el nombre de ${brand.name} fuera de su sitio oficial")
            }
        }
        return null
    }

    /** "bcp.com.bo.verificar.xyz" o "bcp-com-bo.xyz": el dominio oficial como señuelo dentro de otro. */
    private fun embeds(host: String, official: String): Boolean {
        val dotted = ".$host."
        val position = dotted.indexOf(".$official.")
        if (position >= 0) {
            val rest = dotted.substring(position + official.length + 2).trimEnd('.')
            // "algo.bisa.com.br" es otro dominio normal de un país, no un señuelo.
            if (rest.isNotEmpty() && !(rest.length == 2 && '.' !in rest)) return true
        }
        // Solo con tres partes o más, para no confundir nombres como "bisa-com".
        return official.count { it == '.' } >= 2 && host.contains(official.replace('.', '-'))
    }

    private fun hasRiskyMention(tokens: List<String>, name: String): Boolean {
        if (name in tokens && tokens.any { it != name && it in riskWords }) return true
        return tokens.any { token -> riskWords.any { token == name + it || token == it + name } }
    }

    /** Cifras en lugar de letras ("banc0sol") o, en nombres largos, una sola letra distinta. */
    private fun looksLike(label: String, name: String): Boolean {
        if (label == name) return false
        if (deobfuscate(label) == name) return true
        return name.length >= 8 && oneEditApart(label, name)
    }

    private fun deobfuscate(text: String) = text
        .replace('0', 'o').replace('1', 'l').replace('3', 'e').replace('5', 's')

    private fun oneEditApart(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1 || a == b) return false
        var prefix = 0
        while (prefix < a.length && prefix < b.length && a[prefix] == b[prefix]) prefix++
        var suffix = 0
        while (suffix < a.length - prefix && suffix < b.length - prefix &&
            a[a.length - 1 - suffix] == b[b.length - 1 - suffix]
        ) suffix++
        return maxOf(a.length, b.length) - prefix - suffix <= 1
    }

    private companion object {
        val riskWords = setOf(
            "login", "acceso", "ingreso", "seguro", "seguridad", "verificar", "verificacion", "verifica",
            "validar", "actualizar", "actualiza", "clave", "token", "cuenta", "banca", "online", "enlinea",
            "bono", "premio", "regalo", "renta", "soporte", "ayuda", "desbloqueo", "activar", "activacion",
            "confirmar", "pago", "pagos", "bolivia", "movil",
            "envio", "envios", "paquete", "entrega", "seguimiento", "rastreo", "aduana", "tracking",
        )
    }
}
