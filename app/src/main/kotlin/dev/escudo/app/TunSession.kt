package dev.escudo.app

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import android.util.Log
import dev.escudo.core.Decision
import dev.escudo.core.DnsCache
import dev.escudo.core.Detector
import dev.escudo.core.DnsParser
import dev.escudo.core.DnsResponse
import dev.escudo.core.UdpPacket
import dev.escudo.core.Verdict
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Una sesión de la VPN: lee consultas DNS de la TUN, decide y responde. Es dueña del descriptor. */
class TunSession(
    private val tun: ParcelFileDescriptor,
    detector: Detector,
    private val upstream: DohClient,
    private val onFlagged: (Decision) -> Unit,
    private val onFailure: () -> Unit,
) {
    @Volatile
    var detector: Detector = detector

    @Volatile
    private var running = true

    private val cache = DnsCache()          // solo en memoria; se descarta con la sesión
    private val input = FileInputStream(tun.fileDescriptor)
    private val output = FileOutputStream(tun.fileDescriptor)
    // Una consulta lenta (DoH) ocupa un hilo hasta su timeout: con pocos hilos bastaría
    // un proveedor lento para frenar todo. Los hilos ociosos se liberan solos.
    private val workers = ThreadPoolExecutor(
        WORKERS, WORKERS, 10, TimeUnit.SECONDS,
        ArrayBlockingQueue(QUEUE),
        ThreadPoolExecutor.DiscardOldestPolicy(),       // el cliente DNS reintenta
    ).apply { allowCoreThreadTimeOut(true) }
    private val reader = Thread(::readLoop, "escudo-tun")

    fun start() = reader.start()

    /** El hilo lector sale en menos de [POLL_MS] y cierra la interfaz. */
    fun stop() {
        running = false
    }

    private fun readLoop() {
        val buffer = ByteArray(32767)
        val poll = StructPollfd().apply {
            fd = tun.fileDescriptor
            events = OsConstants.POLLIN.toShort()
        }
        try {
            while (running) {
                poll.revents = 0
                if (Os.poll(arrayOf(poll), POLL_MS) <= 0) continue
                if (poll.revents.toInt() and OsConstants.POLLIN == 0) throw IOException("Interfaz TUN cerrada")
                val length = input.read(buffer)
                if (length <= 0) continue
                val packet = UdpPacket.parse(buffer, length) ?: continue
                if (packet.destinationPort != DNS_PORT) continue
                workers.execute { handle(packet) }
            }
        } catch (e: IOException) {
            Log.e(TAG, "Fallo leyendo la TUN", e)
        } catch (e: ErrnoException) {
            Log.e(TAG, "Fallo esperando la TUN", e)
        } finally {
            val unexpected = running
            running = false
            workers.shutdownNow()
            synchronized(output) {
                try {
                    tun.close()
                } catch (e: IOException) {
                    Log.w(TAG, "No se pudo cerrar la TUN", e)
                }
            }
            if (unexpected) onFailure()
        }
    }

    private fun handle(packet: UdpPacket) {
        val query = packet.payload
        val host = DnsParser.parseQueryName(query)
        val current = detector            // la misma lista para toda la consulta, aunque se recarguen
        var decision = host?.let { current.evaluate(it) }
        val answer = if (host == null || decision == null) {
            null
        } else if (decision.verdict == Verdict.BLOCK) {
            DnsResponse.error(query, DnsResponse.NAME_ERROR)
        } else {
            try {
                // La caché va después del detector: una lista nueva o una excepción valen al instante.
                val response = cache.get(query) ?: upstream.resolve(query).also { cache.put(query, it) }
                // Un dominio limpio puede ser un alias (CNAME) de uno bloqueado.
                val aliasBlock = current.evaluateAliases(host, DnsParser.parseCnames(response))
                if (aliasBlock == null) {
                    response
                } else {
                    decision = aliasBlock
                    DnsResponse.error(query, DnsResponse.NAME_ERROR)
                }
            } catch (e: IOException) {
                Log.w(TAG, "Sin respuesta del DNS cifrado: ${e.message}")
                DnsResponse.error(query, DnsResponse.SERVER_FAILURE)
            }
        }
        if (answer != null) reply(packet, answer)
        // Los sospechosos sí se resuelven; el aviso va después de responder para no retrasar la consulta.
        if (decision != null && decision.verdict != Verdict.ALLOW) onFlagged(decision)
    }

    private fun reply(packet: UdpPacket, answer: ByteArray) {
        if (answer.size > MAX_ANSWER) return
        val bytes = packet.buildReply(answer)
        synchronized(output) {
            if (!running) return
            try {
                output.write(bytes)
            } catch (e: IOException) {
                Log.w(TAG, "No se pudo escribir en la TUN", e)
            }
        }
    }

    private companion object {
        const val TAG = "SaveOs"
        const val DNS_PORT = 53
        const val WORKERS = 16
        const val QUEUE = 128
        const val POLL_MS = 500
        const val MAX_ANSWER = 32000
    }
}
