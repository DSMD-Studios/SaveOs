package dev.escudo.core

import java.io.IOException

/**
 * Qué hacer con una consulta DNS: bloquearla, resolverla (con caché) o fallar con limpieza.
 * Es la lógica que antes vivía en `TunSession`; aquí no depende de Android y se puede probar.
 *
 * @param resolve reenvía la consulta al DNS cifrado; puede lanzar [IOException].
 */
class DnsFilter(
    private val cache: DnsCache,
    private val resolve: (ByteArray) -> ByteArray,
    private val onUpstreamError: (IOException) -> Unit = {},
) {
    /**
     * @param answer respuesta para el cliente, o null si la consulta no es válida y no se contesta.
     * @param flagged decisión a avisar al usuario (bloqueo o sospecha), o null si no hay nada que avisar.
     */
    class Outcome(val answer: ByteArray?, val flagged: Decision?)

    fun handle(query: ByteArray, detector: Detector): Outcome {
        val host = DnsParser.parseQueryName(query) ?: return Outcome(null, null)
        var decision = detector.evaluate(host)
        val answer = if (decision.verdict == Verdict.BLOCK) {
            DnsResponse.error(query, DnsResponse.NAME_ERROR)
        } else {
            try {
                // La caché va después del detector: una lista nueva o una excepción valen al instante.
                val response = cache.get(query) ?: resolve(query).also { cache.put(query, it) }
                // Un dominio limpio puede ser un alias (CNAME) de uno bloqueado; también en respuestas guardadas.
                val aliasBlock = detector.evaluateAliases(host, DnsParser.parseCnames(response))
                if (aliasBlock == null) {
                    response
                } else {
                    decision = aliasBlock
                    DnsResponse.error(query, DnsResponse.NAME_ERROR)
                }
            } catch (e: IOException) {
                onUpstreamError(e)
                DnsResponse.error(query, DnsResponse.SERVER_FAILURE)
            }
        }
        // Los sospechosos sí se resuelven; el aviso lo da quien llama, después de responder.
        return Outcome(answer, decision.takeIf { it.verdict != Verdict.ALLOW })
    }
}
