package dev.escudo.app

import java.io.IOException
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DohClientTest {
    private val primary = URL("https://primario.test/dns-query")
    private val backup = URL("https://respaldo.test/dns-query")
    private val query = byteArrayOf(1, 2, 3)

    /** Transporte falso: registra a quién se llamó y falla con los hosts de [down]. */
    private class FakeTransport(val down: MutableSet<String> = mutableSetOf()) : (URL, ByteArray) -> ByteArray {
        val calls = mutableListOf<String>()
        override fun invoke(url: URL, query: ByteArray): ByteArray {
            calls += url.host
            if (url.host in down) throw IOException("${url.host} caído")
            return url.host.toByteArray()
        }
    }

    @Test
    fun `usa el primer proveedor si responde`() {
        val transport = FakeTransport()
        val client = DohClient(listOf(primary, backup), transport)
        assertContentEquals("primario.test".toByteArray(), client.resolve(query))
        assertEquals(listOf("primario.test"), transport.calls)
    }

    @Test
    fun `pasa al respaldo si el primero falla`() {
        val transport = FakeTransport(mutableSetOf("primario.test"))
        val client = DohClient(listOf(primary, backup), transport)
        assertContentEquals("respaldo.test".toByteArray(), client.resolve(query))
        assertEquals(listOf("primario.test", "respaldo.test"), transport.calls)
    }

    @Test
    fun `recuerda el proveedor que funciona y no espera al caido en cada consulta`() {
        val transport = FakeTransport(mutableSetOf("primario.test"))
        val client = DohClient(listOf(primary, backup), transport)
        client.resolve(query)
        transport.calls.clear()
        client.resolve(query)
        client.resolve(query)
        assertEquals(listOf("respaldo.test", "respaldo.test"), transport.calls)
    }

    @Test
    fun `vuelve al primero cuando el respaldo tambien cae`() {
        val transport = FakeTransport(mutableSetOf("primario.test"))
        val client = DohClient(listOf(primary, backup), transport)
        client.resolve(query)                         // ahora el preferido es el respaldo
        transport.down.clear()
        transport.down += "respaldo.test"
        transport.calls.clear()
        assertContentEquals("primario.test".toByteArray(), client.resolve(query))
        assertEquals(listOf("respaldo.test", "primario.test"), transport.calls)
    }

    @Test
    fun `si todos fallan lanza el primer error y conserva los demas`() {
        val transport = FakeTransport(mutableSetOf("primario.test", "respaldo.test"))
        val client = DohClient(listOf(primary, backup), transport)
        val error = assertFailsWith<IOException> { client.resolve(query) }
        assertTrue("primario" in error.message.orEmpty())
        assertEquals(1, error.suppressed.size)
        assertTrue("respaldo" in error.suppressed[0].message.orEmpty())
    }

    @Test
    fun `sin proveedores falla con un mensaje claro`() {
        assertFailsWith<IOException> { DohClient(emptyList(), FakeTransport()).resolve(query) }
    }
}
