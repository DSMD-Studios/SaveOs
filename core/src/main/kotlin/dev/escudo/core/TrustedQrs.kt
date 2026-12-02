package dev.escudo.core

/**
 * QR de pago que el usuario marcó como confiables (la tienda de siempre, un familiar...).
 * Guarda solo la huella, el nombre que puso el usuario y el nombre del comercio que declara el QR.
 */
class TrustedQrs(entries: Collection<Entry> = emptyList()) {

    /** @param merchant nombre del comercio según el QR EMVCo; null en los QR opacos, que no lo muestran. */
    data class Entry(val fingerprint: String, val label: String, val merchant: String?) {
        /** Valor para guardar en el teléfono (la huella va aparte, como clave). */
        fun encode(): String = label + SEPARATOR + (merchant ?: "")

        companion object {
            fun decode(fingerprint: String, value: String): Entry? {
                if (fingerprint.isBlank()) return null
                val label = value.substringBefore(SEPARATOR).takeIf { it.isNotBlank() } ?: return null
                val merchant = value.substringAfter(SEPARATOR, "").takeIf { it.isNotBlank() }
                return Entry(fingerprint, label, merchant)
            }
        }
    }

    sealed interface Match {
        /** Es exactamente un QR guardado. */
        data class Same(val label: String) : Match

        /** Mismo nombre de comercio que uno guardado, pero otra cuenta: señal de un QR cambiado. */
        data class SameNameOtherAccount(val label: String) : Match

        /** No coincide con nada; [saved] es cuántos QR hay guardados. */
        data class Unknown(val saved: Int) : Match
    }

    val entries: List<Entry> = entries.toList()

    fun check(fingerprint: String, merchant: String?): Match {
        entries.firstOrNull { it.fingerprint == fingerprint }?.let { return Match.Same(it.label) }
        val name = merchant?.let(::normalize)?.takeIf { it.isNotEmpty() }
        if (name != null) {
            entries.firstOrNull { it.merchant != null && normalize(it.merchant) == name }
                ?.let { return Match.SameNameOtherAccount(it.label) }
        }
        return Match.Unknown(entries.size)
    }

    /** @return la lista con [entry] añadida (reemplaza la que tenga la misma huella), o null si ya hay [MAX_ENTRIES]. */
    fun plus(entry: Entry): TrustedQrs? {
        val clean = entry.copy(label = clean(entry.label, MAX_LABEL), merchant = entry.merchant?.let { clean(it, MAX_LABEL) })
        if (clean.label.isEmpty()) return null
        val others = entries.filter { it.fingerprint != clean.fingerprint }
        if (others.size >= MAX_ENTRIES) return null
        return TrustedQrs(others + clean)
    }

    fun minus(fingerprint: String): TrustedQrs = TrustedQrs(entries.filter { it.fingerprint != fingerprint })

    /** Sin mayúsculas, tildes ni espacios repetidos: "Tienda  José" y "tienda jose" son el mismo nombre. */
    private fun normalize(text: String): String =
        Homograph.fold(text.lowercase()).replace(Regex("\\s+"), " ").trim()

    companion object {
        const val MAX_ENTRIES = 50
        const val MAX_LABEL = 40
        private const val SEPARATOR = '\u001F'

        /** Quita saltos de línea y separadores, recorta espacios y limita el largo. */
        fun clean(text: String, max: Int): String =
            text.filter { !it.isISOControl() && it != SEPARATOR }.trim().take(max).trim()
    }
}
