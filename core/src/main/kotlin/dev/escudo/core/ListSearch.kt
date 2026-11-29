package dev.escudo.core

/** Consultas sobre las listas para poder mostrarlas y comprobarlas. */
object ListSearch {

    /** Acepta un dominio, un enlace o un dominio escrito como "sitio[.]com". */
    fun hostFrom(input: String): String? {
        val text = input.trim().replace("[.]", ".").substringAfter("://")
        val host = text.takeWhile { it != '/' && it != '?' && it != '#' }
            .substringAfterLast('@').substringBefore(':').trimEnd('.').lowercase()
        return host.takeIf { it.contains('.') && it.none { c -> c.isWhitespace() } }
    }

    /** @return la entrada de la lista que cubre a [host] (él mismo o un dominio padre), o null. */
    fun findEntry(host: String, entries: Sequence<String>): String? {
        val candidates = generateSequence(host) { it.substringAfter('.', "").ifEmpty { null } }.toSet()
        return entries.firstOrNull { it in candidates }
    }

    /** Hasta [count] entradas repartidas a lo largo de una lista de [total] elementos. */
    fun sample(entries: Sequence<String>, total: Int, count: Int): List<String> {
        if (total <= 0 || count <= 0) return emptyList()
        val step = maxOf(1, total / count)
        return entries.filterIndexed { index, _ -> index % step == step / 2 }.take(count).toList()
    }

    /** "sitio.com" -> "sitio[.]com": se lee igual, pero no se puede tocar ni abrir por accidente. */
    fun defang(domain: String): String {
        val dot = domain.lastIndexOf('.')
        return if (dot < 0) domain else domain.substring(0, dot) + "[.]" + domain.substring(dot + 1)
    }
}
